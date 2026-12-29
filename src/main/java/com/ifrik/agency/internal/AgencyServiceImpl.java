package com.ifrik.agency.internal;

import com.ifrik.agency.AgencyPermission;
import com.ifrik.agency.AgencyService;
import com.ifrik.agency.AgencyStatus;
import com.ifrik.agency.AgencyType;
import com.ifrik.agency.AgencyView;
import com.ifrik.agency.AgentDesk;
import com.ifrik.agency.NewAgency;
import com.ifrik.agency.UvEvents;
import com.ifrik.agency.UvPosition;
import com.ifrik.agency.UvRequestStatus;
import com.ifrik.agency.UvRequestView;
import com.ifrik.collection.CollectionCatalog;
import com.ifrik.identity.NewUser;
import com.ifrik.identity.UserDirectory;
import com.ifrik.identity.UserSummary;
import com.ifrik.ledger.Account;
import com.ifrik.ledger.Ledger.Entry;
import com.ifrik.ledger.Ledger;
import com.ifrik.ledger.UvOperationType;
import com.ifrik.ledger.UvOperationView;
import com.ifrik.shared.Actor;
import com.ifrik.shared.ApiException;
import com.ifrik.shared.Canonical;
import com.ifrik.shared.ErrorCode;
import com.ifrik.shared.Hashing;
import com.ifrik.shared.PageResponse;
import com.ifrik.shared.Reasons;
import com.ifrik.shared.Role;
import com.ifrik.shared.Versions;
import com.ifrik.transfer.AgencyTransferView;
import com.ifrik.transfer.AgencyTransfers;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class AgencyServiceImpl implements AgencyService {

    /** Plafond technique d'un mouvement du réseau, contre les fautes de frappe. */
    private static final long MAX_AMOUNT_XAF = 1_000_000_000L;

    private final AgencyRepository agencies;
    private final UvRequestRepository requests;
    private final Network network;
    private final Ledger ledger;
    private final AgencyTransfers transfers;
    private final UserDirectory users;
    private final CollectionCatalog catalog;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final TransactionTemplate tx;

    AgencyServiceImpl(AgencyRepository agencies, UvRequestRepository requests, Network network, Ledger ledger,
            AgencyTransfers transfers, UserDirectory users, CollectionCatalog catalog,
            ApplicationEventPublisher events, Clock clock, PlatformTransactionManager transactionManager) {
        this.agencies = agencies;
        this.requests = requests;
        this.network = network;
        this.ledger = ledger;
        this.transfers = transfers;
        this.users = users;
        this.catalog = catalog;
        this.events = events;
        this.clock = clock;
        this.tx = new TransactionTemplate(transactionManager);
    }

    // ---------------------------------------------------------------- super partenaire ou agent

    @Override
    @Transactional(readOnly = true)
    public AgencyView mine(Actor actor) {
        return view(network.own(actor));
    }

    @Override
    @Transactional
    public AgencyView setLowBalanceThreshold(Actor actor, Long thresholdXaf, Long version) {
        Agency agency = network.own(actor);
        Versions.check(version, agency.getVersion());
        if (thresholdXaf == null || thresholdXaf < 0 || thresholdXaf > MAX_AMOUNT_XAF) {
            throw ApiException.validation("lowBalanceThresholdXaf", "Seuil invalide.");
        }
        agency.setLowBalanceThresholdXaf(thresholdXaf);
        return view(agencies.saveAndFlush(agency));
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<UvOperationView> myOperations(Actor actor, Pageable pageable) {
        return ledger.operations(Account.floatOf(network.own(actor).getId()), pageable);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<UvOperationView> myCommissions(Actor actor, Pageable pageable) {
        return ledger.operations(Account.commissionOf(network.own(actor).getId()), pageable);
    }

    @Override
    public AgencyView payOutCommissions(Actor actor, Long amountXaf, String idempotencyKey) {
        String hash = hash(UvOperationType.COMMISSION_PAYOUT, amountXaf);
        ledger.once(actor.userId(), idempotencyKey, hash, key -> {
            UUID id = network.ownActive(actor).getId();
            ledger.post(actor.userId(), key, hash, List.of(Entry.of(UvOperationType.COMMISSION_PAYOUT,
                    Account.commissionOf(id), Account.floatOf(id), amount(amountXaf), null)));
        });
        return reload(actor);
    }

    @Override
    @Transactional
    public UvRequestView requestUv(Actor actor, Long amountXaf, String paymentReference) {
        Agency agency = network.ownActive(actor);
        UvRequest request = requests.saveAndFlush(new UvRequest(agency.getId(), amount(amountXaf),
                blankToNull(paymentReference)));
        return requestView(request, agency);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<UvRequestView> myRequests(Actor actor, Pageable pageable) {
        return requestViews(requests.findByAgencyId(network.own(actor).getId(), pageable));
    }

    @Override
    public AgencyView returnUv(Actor actor, Long amountXaf, String idempotencyKey) {
        String hash = hash(UvOperationType.RETURN, amountXaf);
        ledger.once(actor.userId(), idempotencyKey, hash, key -> {
            Agency agency = network.ownActive(actor);
            Agency supplier = agency.getSuperPartnerId() == null ? null : network.load(agency.getSuperPartnerId());
            network.move(UvOperationType.RETURN, agency, supplier, amount(amountXaf), null, actor, key, hash);
        });
        return reload(actor);
    }

    // ---------------------------------------------------------------- super partenaire

    @Override
    @Transactional
    public AgencyView createAgent(Actor actor, NewAgency agent) {
        Agency superPartner = network.ownActive(superPartner(actor));
        return create(actor, agent, Role.AGENT, superPartner.getId(), superPartner.getCountry());
    }

    @Override
    @Transactional(readOnly = true)
    public List<AgencyView> myAgents(Actor actor) {
        return views(agencies.findBySuperPartnerIdOrderByCodeAsc(network.own(superPartner(actor)).getId()));
    }

    @Override
    @Transactional(readOnly = true)
    public AgencyView myAgent(Actor actor, UUID agentId) {
        return view(network.agentOf(network.own(superPartner(actor)), agentId));
    }

    @Override
    @Transactional
    public AgencyView setAgentStatus(Actor actor, UUID agentId, AgencyStatus status, Long version) {
        return setStatus(network.agentOf(network.ownActive(superPartner(actor)), agentId), status, version);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<UvOperationView> agentOperations(Actor actor, UUID agentId, Pageable pageable) {
        Agency agent = network.agentOf(network.own(superPartner(actor)), agentId);
        return ledger.operations(Account.floatOf(agent.getId()), pageable);
    }

    @Override
    public AgencyView supply(Actor actor, UUID agentId, Long amountXaf, String paymentReference,
            String idempotencyKey) {
        String reference = blankToNull(paymentReference);
        String hash = hash(UvOperationType.SUPPLY, agentId, amountXaf, reference);
        ledger.once(actor.userId(), idempotencyKey, hash, key -> {
            Agency superPartner = network.ownActive(superPartner(actor));
            Agency agent = network.agentOf(superPartner, agentId);
            network.requireActive(agent);
            network.move(UvOperationType.SUPPLY, superPartner, agent, amount(amountXaf), reference, actor, key, hash);
            publishReceived(agent, amountXaf);
        });
        return reload(actor);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<UvRequestView> agentRequests(Actor actor, UvRequestStatus status, Pageable pageable) {
        return requestViews(requests.findForSuperPartner(network.own(superPartner(actor)).getId(), status, pageable));
    }

    // ---------------------------------------------------------------- agent : transferts IFRIK

    @Override
    @Transactional(readOnly = true)
    public AgencyTransferView findTransfer(Actor actor, String reference) {
        return transfers.find(transferDesk(actor, network.mine(actor)), reference);
    }

    @Override
    @Transactional
    public AgencyTransferView cashIn(Actor actor, String reference, Long version, Long receivedXaf) {
        AgentDesk.Desk desk = network.mine(actor);
        if (!network.load(desk.agencyId()).getPermissions().contains(AgencyPermission.CASH_COLLECTION)) {
            throw new ApiException(ErrorCode.AGENCY_NOT_AUTHORIZED,
                    "IFRIK n'a pas habilité votre agence à encaisser des transferts.");
        }
        AgencyTransferView t = transfers.cashIn(transferDesk(actor, desk), reference, version, receivedXaf);
        network.post(desk, actor.userId(), null, null, List.of(new Entry(UvOperationType.CASH_IN,
                Account.floatOf(desk.agencyId()), Account.ISSUER, t.cashXaf(), t.id(), t.reference())));
        return t;
    }

    /** Sans {@code @Transactional} : l'essai de code doit rester compté même si le retrait échoue. */
    @Override
    public AgencyTransferView cashOut(Actor actor, String reference, Long version, String pickupCode) {
        transfers.checkPickupCode(transferDesk(actor, network.mine(actor)), reference, pickupCode);
        return tx.execute(status -> {
            AgentDesk.Desk desk = network.mine(actor);
            AgencyTransferView t = transfers.cashOut(transferDesk(actor, desk), reference, version, pickupCode);
            network.post(desk, actor.userId(), null, null, List.of(new Entry(UvOperationType.CASH_OUT,
                    Account.ISSUER, Account.floatOf(desk.agencyId()), t.cashXaf(), t.id(), t.reference())));
            return t;
        });
    }

    private static AgencyTransfers.Desk transferDesk(Actor actor, AgentDesk.Desk desk) {
        return new AgencyTransfers.Desk(actor, desk.agencyId(), desk.country(), desk.name());
    }

    // ---------------------------------------------------------------- IFRIK

    @Override
    @Transactional(readOnly = true)
    public PageResponse<AgencyView> search(AgencyType type, AgencyStatus status, UUID superPartnerId, String country,
            Pageable pageable) {
        Page<Agency> page = agencies.search(type, status, superPartnerId,
                country == null ? null : country.toUpperCase(Locale.ROOT), pageable);
        Map<UUID, AgencyView> views = views(page.getContent()).stream()
                .collect(Collectors.toMap(AgencyView::id, Function.identity()));
        return PageResponse.of(page, a -> views.get(a.getId()));
    }

    @Override
    @Transactional(readOnly = true)
    public AgencyView get(UUID agencyId) {
        return view(network.load(agencyId));
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<UvOperationView> operations(UUID agencyId, Pageable pageable) {
        return ledger.operations(Account.floatOf(network.load(agencyId).getId()), pageable);
    }

    @Override
    @Transactional
    public AgencyView createSuperPartner(Actor actor, String rawCountry, NewAgency superPartner) {
        requireRole(actor.role() == Role.ADMIN);
        String country = rawCountry.strip().toUpperCase(Locale.ROOT);
        if (catalog.country(country).isEmpty()) {
            throw ApiException.validation("country", "Pays inconnu.");
        }
        return create(actor, superPartner, Role.SUPER_PARTNER, null, country);
    }

    /** IFRIK ne suspend que les super partenaires : leurs agents ne dépendent que d'eux. */
    @Override
    @Transactional
    public AgencyView setSuperPartnerStatus(Actor actor, UUID superPartnerId, AgencyStatus status, Long version) {
        requireRole(actor.role() == Role.ADMIN);
        return setStatus(loadSuperPartner(superPartnerId), status, version);
    }

    @Override
    @Transactional
    public AgencyView setPermissions(Actor actor, UUID agencyId, Set<AgencyPermission> permissions, Long version) {
        requireRole(actor.role() == Role.ADMIN);
        Agency agency = network.load(agencyId);
        Versions.check(version, agency.getVersion());
        if (!permissions.stream().allMatch(p -> p.isFor(agency.getType()))) {
            throw ApiException.validation("permissions", "KYC_APPROVAL est réservée aux super partenaires, "
                    + "CASH_COLLECTION aux agents.");
        }
        agency.setPermissions(permissions);
        return view(agencies.saveAndFlush(agency));
    }

    @Override
    public AgencyView issue(Actor actor, UUID superPartnerId, Long amountXaf, String paymentReference,
            String idempotencyKey) {
        requireRole(actor.isStaff());
        String reference = blankToNull(paymentReference);
        String hash = hash(UvOperationType.ISSUE, superPartnerId, amountXaf, reference);
        ledger.once(actor.userId(), idempotencyKey, hash, key -> {
            Agency superPartner = loadSuperPartner(superPartnerId);
            network.requireActive(superPartner);
            network.move(UvOperationType.ISSUE, null, superPartner, amount(amountXaf), reference, actor, key, hash);
            publishReceived(superPartner, amountXaf);
        });
        return view(network.load(superPartnerId));
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<UvRequestView> superPartnerRequests(UvRequestStatus status, Pageable pageable) {
        return requestViews(requests.findForIfrik(status, pageable));
    }

    @Override
    @Transactional(readOnly = true)
    public UvPosition position() {
        Map<Account.Kind, Long> t = ledger.totals();
        long agencyUv = t.get(Account.Kind.FLOAT);
        long commissions = t.get(Account.Kind.COMMISSION);
        long wallets = t.get(Account.Kind.WALLET);
        return new UvPosition(agencyUv + commissions + wallets, agencyUv, commissions, wallets,
                t.get(Account.Kind.FEES), t.get(Account.Kind.TAX));
    }

    // ---------------------------------------------------------------- décision sur une demande d'UV

    @Override
    @Transactional
    public UvRequestView approve(Actor actor, UUID requestId, Long version) {
        UvRequest request = loadForDecision(actor, requestId, version);
        Agency agency = network.load(request.getAgencyId());
        network.requireActive(agency);
        decide(actor, request, agency, UvRequestStatus.APPROVED, null);
        Agency supplier = agency.getSuperPartnerId() == null ? null : network.load(agency.getSuperPartnerId());
        network.move(supplier == null ? UvOperationType.ISSUE : UvOperationType.SUPPLY, supplier, agency,
                request.getAmountXaf(), request.getPaymentReference(), actor, null, null);
        return requestView(request, agency);
    }

    @Override
    @Transactional
    public UvRequestView reject(Actor actor, UUID requestId, Long version, String reason) {
        UvRequest request = loadForDecision(actor, requestId, version);
        Agency agency = network.load(request.getAgencyId());
        decide(actor, request, agency, UvRequestStatus.REJECTED, Reasons.required(reason));
        return requestView(request, agency);
    }

    private void decide(Actor actor, UvRequest request, Agency agency, UvRequestStatus decision, String reason) {
        Instant now = clock.instant();
        request.decide(decision, actor.userId(), reason, now);
        requests.saveAndFlush(request);
        events.publishEvent(new UvEvents.UvRequestDecided(UUID.randomUUID(), request.getId(),
                agency.getManagerUserId(), request.getAmountXaf(), decision == UvRequestStatus.APPROVED, reason, now));
    }

    /** IFRIK décide pour un super partenaire, lui pour ses agents. Toute autre demande répond 404. */
    private UvRequest loadForDecision(Actor actor, UUID requestId, Long version) {
        UUID approver = actor.isStaff() ? null : network.ownActive(superPartner(actor)).getId();
        UvRequest request = requests.findById(requestId)
                .filter(r -> Objects.equals(network.load(r.getAgencyId()).getSuperPartnerId(), approver))
                .orElseThrow(() -> ApiException.notFound("Demande introuvable."));
        Versions.check(version, request.getVersion());
        return request;
    }

    // ---------------------------------------------------------------- outils

    private AgencyView create(Actor actor, NewAgency in, Role role, UUID superPartnerId, String country) {
        NewAgency.Manager m = in.manager();
        UserSummary manager = users.createUser(new NewUser(m.email(), m.phone(), m.displayName(), m.password(), role,
                actor.userId()));
        String code = (role == Role.AGENT ? "AGT-%04d" : "SPR-%04d").formatted(agencies.nextCodeNumber());
        Agency agency = agencies.saveAndFlush(new Agency(code, in.name().strip(), superPartnerId, manager.id(),
                country, in.city().strip(), blankToNull(in.address())));
        ledger.open(Account.floatOf(agency.getId()), code + " " + agency.getName());
        ledger.open(Account.commissionOf(agency.getId()), code + " " + agency.getName() + " (commissions)");
        return view(agency);
    }

    private AgencyView setStatus(Agency agency, AgencyStatus status, Long version) {
        Versions.check(version, agency.getVersion());
        agency.setStatus(status);
        return view(agencies.saveAndFlush(agency));
    }

    private Agency loadSuperPartner(UUID id) {
        return agencies.findById(id).filter(a -> a.getType() == AgencyType.SUPER_PARTNER)
                .orElseThrow(() -> ApiException.notFound("Super partenaire introuvable."));
    }

    private void publishReceived(Agency agency, long amount) {
        events.publishEvent(new UvEvents.UvReceived(UUID.randomUUID(), agency.getManagerUserId(), amount,
                clock.instant()));
    }

    private static Actor superPartner(Actor actor) {
        requireRole(actor.role() == Role.SUPER_PARTNER);
        return actor;
    }

    private static void requireRole(boolean allowed) {
        if (!allowed) {
            throw new ApiException(ErrorCode.ACCESS_DENIED);
        }
    }

    private static String hash(Object... parts) {
        return Hashing.sha256(Canonical.of(parts));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }

    private static long amount(Long amountXaf) {
        if (amountXaf == null || amountXaf <= 0 || amountXaf > MAX_AMOUNT_XAF) {
            throw new ApiException(ErrorCode.AMOUNT_OUT_OF_RANGE,
                    "Le montant doit être compris entre 1 et " + MAX_AMOUNT_XAF + " XAF.");
        }
        return amountXaf;
    }

    private AgencyView reload(Actor actor) {
        return view(network.own(actor));
    }

    private AgencyView view(Agency agency) {
        return views(List.of(agency)).getFirst();
    }

    private List<AgencyView> views(Collection<Agency> list) {
        List<UUID> ids = list.stream().map(Agency::getId).toList();
        Map<UUID, Long> balances = ledger.balances(Account.Kind.FLOAT, ids);
        Map<UUID, Long> commissions = ledger.balances(Account.Kind.COMMISSION, ids);
        Map<UUID, UserSummary> managers = users.findAll(list.stream().map(Agency::getManagerUserId).toList());
        return list.stream().map(a -> new AgencyView(a.getId(), a.getCode(), a.getName(), a.getType(),
                a.getSuperPartnerId(), a.getManagerUserId(), managers.get(a.getManagerUserId()).displayName(),
                a.getCountry(), a.getCity(), a.getAddress(), a.getStatus(), a.getPermissions(), balances.get(a.getId()),
                commissions.get(a.getId()), a.getLowBalanceThresholdXaf(), a.getCreatedAt(), a.getVersion())).toList();
    }

    private PageResponse<UvRequestView> requestViews(Page<UvRequest> page) {
        Map<UUID, Agency> byId = agencies
                .findAllById(page.getContent().stream().map(UvRequest::getAgencyId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(Agency::getId, Function.identity()));
        return PageResponse.of(page, r -> requestView(r, byId.get(r.getAgencyId())));
    }

    private static UvRequestView requestView(UvRequest r, Agency a) {
        return new UvRequestView(r.getId(), a.getId(), a.getCode(), a.getName(), r.getAmountXaf(),
                r.getPaymentReference(), r.getStatus(), r.getReason(), r.getDecidedAt(), r.getCreatedAt(),
                r.getVersion());
    }
}
