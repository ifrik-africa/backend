package com.ifrik.ledger.internal;

import com.ifrik.ledger.Account;
import com.ifrik.ledger.Ledger;
import com.ifrik.ledger.UvOperationType;
import com.ifrik.ledger.UvOperationView;
import com.ifrik.shared.ApiException;
import com.ifrik.shared.ErrorCode;
import com.ifrik.shared.PageResponse;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** En SQL direct : les comptes sont verrouillés, contrôlés et changés dans la base, jamais depuis une valeur relue. */
@Service
class JdbcLedger implements Ledger {

    private final JdbcClient jdbc;
    private final Clock clock;
    private final TransactionTemplate tx;

    JdbcLedger(JdbcClient jdbc, Clock clock, PlatformTransactionManager transactionManager) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void open(Account account, String label) {
        jdbc.sql("insert into uv_account (id, kind, owner_id, label) values (?, ?, ?, ?)")
                .params(UUID.randomUUID(), account.kind().name(), account.ownerId(), label).update();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Receipt post(UUID actorUserId, String key, String hash, List<Entry> all) {
        List<Entry> entries = all.stream().filter(e -> e.amountXaf() != 0).toList();
        Map<Account, UUID> ids = new HashMap<>();
        entries.stream().flatMap(e -> Stream.of(e.from(), e.to())).distinct()
                .forEach(a -> ids.put(a, accountId(a)));
        // Tous les comptes d'abord, toujours dans le même ordre : deux opérations croisées ne se bloquent pas.
        jdbc.sql("select id from uv_account where id in (:ids) order by id for update").param("ids", ids.values())
                .query(UUID.class).list();
        UUID operationId = UUID.randomUUID();
        Timestamp now = Timestamp.from(clock.instant());
        Map<Account, Long> balances = new HashMap<>();
        boolean first = true;
        for (Entry e : entries) {
            long fromAfter = add(ids.get(e.from()), e.from(), -e.amountXaf());
            long toAfter = add(ids.get(e.to()), e.to(), e.amountXaf());
            balances.put(e.from(), fromAfter);
            balances.put(e.to(), toAfter);
            jdbc.sql("""
                    insert into uv_operation (group_id, type, from_account_id, to_account_id, amount_xaf,
                        from_balance_after_xaf, to_balance_after_xaf, transfer_id, reference, actor_user_id,
                        idempotency_key, idempotency_request_hash, created_at)
                    values (:group, :type, :from, :to, :amount, :fromAfter, :toAfter, :transferId, :reference, :actor,
                        :key, :hash, :now)""")
                    .param("group", operationId).param("type", e.type().name()).param("from", ids.get(e.from()))
                    .param("to", ids.get(e.to())).param("amount", e.amountXaf()).param("fromAfter", fromAfter)
                    .param("toAfter", toAfter).param("transferId", e.transferId(), Types.OTHER)
                    .param("reference", e.reference(), Types.VARCHAR).param("actor", actorUserId)
                    .param("key", first ? key : null, Types.VARCHAR).param("hash", first ? hash : null, Types.VARCHAR)
                    .param("now", now).update();
            first = false;
        }
        return new Receipt(operationId, Map.copyOf(balances));
    }

    private long add(UUID id, Account account, long delta) {
        boolean mayBeNegative = account.kind() == Account.Kind.ISSUER || account.kind() == Account.Kind.FEES;
        return jdbc.sql("""
                update uv_account set balance_xaf = balance_xaf + :delta
                where id = :id and (:free or balance_xaf + :delta >= 0) returning balance_xaf""")
                .param("delta", delta).param("id", id).param("free", mayBeNegative).query(Long.class).optional()
                .orElseThrow(() -> new ApiException(account.kind() == Account.Kind.WALLET
                        ? ErrorCode.INSUFFICIENT_FUNDS : ErrorCode.INSUFFICIENT_UV));
    }

    private UUID accountId(Account a) {
        return jdbc.sql("select id from uv_account where kind = :kind and owner_id is not distinct from :owner")
                .param("kind", a.kind().name()).param("owner", a.ownerId(), Types.OTHER).query(UUID.class).single();
    }

    @Override
    public void once(UUID actorUserId, String rawKey, String hash, Consumer<String> operation) {
        String key = rawKey == null ? "" : rawKey.strip();
        if (!key.matches("[\\x21-\\x7E]{1,64}")) {
            throw ApiException.validation("Idempotency-Key",
                    "En-tête obligatoire : 1 à 64 caractères ASCII visibles, sans espace.");
        }
        if (alreadyDone(actorUserId, key, hash)) {
            return;
        }
        try {
            tx.executeWithoutResult(status -> operation.accept(key));
        } catch (DataIntegrityViolationException | ApiException e) {
            // La même requête a pu aboutir en parallèle : contrainte unique, ou solde déjà dépensé par elle.
            if (!alreadyDone(actorUserId, key, hash)) {
                throw e;
            }
        }
    }

    private boolean alreadyDone(UUID actorUserId, String key, String hash) {
        return jdbc.sql("select idempotency_request_hash from uv_operation where actor_user_id = ? and idempotency_key = ?")
                .params(actorUserId, key).query(String.class).optional().map(previous -> {
                    if (!previous.equals(hash)) {
                        throw new ApiException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
                    }
                    return true;
                }).orElse(false);
    }

    @Override
    public Map<UUID, Long> balances(Account.Kind kind, Collection<UUID> ownerIds) {
        Map<UUID, Long> balances = new HashMap<>();
        if (!ownerIds.isEmpty()) {
            jdbc.sql("select owner_id, balance_xaf from uv_account where kind = :kind and owner_id in (:ids)")
                    .param("kind", kind.name()).param("ids", ownerIds).query(rs -> {
                        balances.put(rs.getObject("owner_id", UUID.class), rs.getLong("balance_xaf"));
                    });
        }
        return balances;
    }

    @Override
    public Map<Account.Kind, Long> totals() {
        Map<Account.Kind, Long> totals = new EnumMap<>(Account.Kind.class);
        for (Account.Kind kind : Account.Kind.values()) {
            totals.put(kind, 0L);
        }
        jdbc.sql("select kind, sum(balance_xaf) as total from uv_account group by kind").query(rs -> {
            totals.put(Account.Kind.valueOf(rs.getString("kind")), rs.getLong("total"));
        });
        return totals;
    }

    @Override
    public long spentSince(Account account, Collection<UvOperationType> types, Instant since) {
        return jdbc.sql("""
                select coalesce(sum(amount_xaf), 0) from uv_operation
                where from_account_id = :id and type in (:types) and created_at >= :since""")
                .param("id", accountId(account)).param("types", types.stream().map(Enum::name).toList())
                .param("since", Timestamp.from(since)).query(Long.class).single();
    }

    @Override
    public PageResponse<UvOperationView> operations(Account of, Pageable pageable) {
        UUID account = accountId(of);
        List<UvOperationView> rows = jdbc.sql("""
                select o.*, o.to_account_id = :account as incoming, c.label as counterparty
                from uv_operation o
                join uv_account c on c.id = case when o.to_account_id = :account then o.from_account_id
                    else o.to_account_id end
                where o.from_account_id = :account or o.to_account_id = :account
                order by o.id desc limit :size offset :offset""")
                .param("account", account).param("size", pageable.getPageSize()).param("offset", pageable.getOffset())
                .query((rs, n) -> {
                    boolean incoming = rs.getBoolean("incoming");
                    long amount = rs.getLong("amount_xaf");
                    return new UvOperationView(rs.getLong("id"), rs.getObject("group_id", UUID.class),
                            UvOperationType.valueOf(rs.getString("type")), incoming ? amount : -amount,
                            rs.getLong(incoming ? "to_balance_after_xaf" : "from_balance_after_xaf"),
                            rs.getString("counterparty"), rs.getString("reference"),
                            rs.getTimestamp("created_at").toInstant());
                }).list();
        long total = jdbc.sql("select count(*) from uv_operation where from_account_id = :a or to_account_id = :a")
                .param("a", account).query(Long.class).single();
        return PageResponse.of(new PageImpl<>(rows, pageable, total));
    }
}
