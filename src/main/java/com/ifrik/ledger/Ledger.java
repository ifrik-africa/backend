package com.ifrik.ledger;

import com.ifrik.shared.PageResponse;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.data.domain.Pageable;

/** Grand livre des UV. Une écriture débite un compte, crédite l'autre, et n'est jamais modifiée ensuite. */
public interface Ledger {

    /** Mouvement de {@code from} vers {@code to}. Un montant nul est ignoré (frais ou commission à 0). */
    record Entry(UvOperationType type, Account from, Account to, long amountXaf, UUID transferId, String reference) {

        public static Entry of(UvOperationType type, Account from, Account to, long amountXaf, String reference) {
            return new Entry(type, from, to, amountXaf, null, reference);
        }
    }

    /** Résultat : identifiant de l'opération et solde de chaque compte touché. */
    record Receipt(UUID operationId, Map<Account, Long> balances) {
    }

    /** {@code label} : nom affiché dans le relevé de l'autre partie. */
    void open(Account account, String label);

    /**
     * Passe toutes les écritures, ou aucune, dans la transaction en cours. Solde insuffisant : INSUFFICIENT_UV pour une
     * agence, INSUFFICIENT_FUNDS pour un client. {@code key} et {@code hash} viennent de {@link #once}, sinon null.
     */
    Receipt post(UUID actorUserId, String key, String hash, List<Entry> entries);

    /**
     * Exécute {@code operation} dans une transaction, une seule fois par auteur et par clé (en-tête Idempotency-Key) :
     * un double clic ne déplace pas deux fois l'argent. {@code operation} reçoit la clé à donner à {@link #post}.
     */
    void once(UUID actorUserId, String rawKey, String hash, Consumer<String> operation);

    Map<UUID, Long> balances(Account.Kind kind, Collection<UUID> ownerIds);

    /** Somme des soldes par type de compte. */
    Map<Account.Kind, Long> totals();

    /** Total sorti d'un compte pour ces opérations depuis une date. */
    long spentSince(Account account, Collection<UvOperationType> types, Instant since);

    /** Relevé, du plus récent au plus ancien. */
    PageResponse<UvOperationView> operations(Account account, Pageable pageable);
}
