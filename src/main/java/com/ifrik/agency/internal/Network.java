package com.ifrik.agency.internal;

import com.ifrik.agency.AgencyAccess;
import com.ifrik.agency.AgencyPermission;
import com.ifrik.agency.AgencyStatus;
import com.ifrik.agency.AgencyType;
import com.ifrik.agency.AgentDesk;
import com.ifrik.agency.UvEvents;
import com.ifrik.ledger.Account;
import com.ifrik.ledger.Ledger.Entry;
import com.ifrik.ledger.Ledger.Receipt;
import com.ifrik.ledger.Ledger;
import com.ifrik.ledger.Tariffs.Commissions;
import com.ifrik.ledger.Tariffs;
import com.ifrik.ledger.UvOperationType;
import com.ifrik.shared.Actor;
import com.ifrik.shared.ApiException;
import com.ifrik.shared.ErrorCode;
import com.ifrik.shared.Role;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/** Règles communes du réseau : qui agit pour quelle agence, suspensions, commissions et alerte de solde bas. */
@Component
class Network implements AgentDesk, AgencyAccess {

    private final AgencyRepository agencies;
    private final Ledger ledger;
    private final Tariffs tariffs;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    Network(AgencyRepository agencies, Ledger ledger, Tariffs tariffs, ApplicationEventPublisher events, Clock clock) {
        this.agencies = agencies;
        this.ledger = ledger;
        this.tariffs = tariffs;
        this.events = events;
        this.clock = clock;
    }

    Agency own(Actor actor) {
        if (!actor.role().isAgency()) {
            throw new ApiException(ErrorCode.ACCESS_DENIED);
        }
        return agencies.findByManagerUserId(actor.userId()).orElseThrow(Network::notFound);
    }

    Agency ownActive(Actor actor) {
        Agency agency = own(actor);
        requireActive(agency);
        return agency;
    }

    /** L'agent {@code agentId} du super partenaire ; 404 si c'est celui d'un autre. */
    Agency agentOf(Agency superPartner, UUID agentId) {
        return agencies.findById(agentId).filter(a -> superPartner.getId().equals(a.getSuperPartnerId()))
                .orElseThrow(Network::notFound);
    }

    void requireActive(Agency agency) {
        boolean superPartnerSuspended = agency.getSuperPartnerId() != null
                && load(agency.getSuperPartnerId()).getStatus() == AgencyStatus.SUSPENDED;
        if (agency.getStatus() == AgencyStatus.SUSPENDED || superPartnerSuspended) {
            throw new ApiException(ErrorCode.AGENCY_SUSPENDED);
        }
    }

    Agency load(UUID id) {
        return agencies.findById(id).orElseThrow(Network::notFound);
    }

    static ApiException notFound() {
        return ApiException.notFound("Agence introuvable.");
    }

    /** UV entre IFRIK, un super partenaire et ses agents. */
    void move(UvOperationType type, Agency from, Agency to, long amount, String reference, Actor actor, String key,
            String hash) {
        Receipt receipt = ledger.post(actor.userId(), key, hash,
                List.of(Entry.of(type, floatOf(from), floatOf(to), amount, reference)));
        if (from != null) {
            warnIfLow(from, receipt, amount);
        }
    }

    private static Account floatOf(Agency agency) {
        return agency == null ? Account.ISSUER : Account.floatOf(agency.getId());
    }

    @Override
    public Set<UUID> kycApprovalScope(Actor actor) {
        Agency agency = ownActive(actor);
        if (!agency.getPermissions().contains(AgencyPermission.KYC_APPROVAL)) {
            return Set.of();
        }
        Set<UUID> scope = new HashSet<>(Set.of(agency.getId()));
        agencies.findBySuperPartnerIdOrderByCodeAsc(agency.getId()).forEach(a -> scope.add(a.getId()));
        return scope;
    }

    // ---------------------------------------------------------------- guichet de l'agent

    @Override
    public Desk mine(Actor actor) {
        if (actor.role() != Role.AGENT) {
            throw new ApiException(ErrorCode.ACCESS_DENIED);
        }
        return desk(ownActive(actor));
    }

    @Override
    public Desk active(UUID agencyId) {
        Agency agent = load(agencyId);
        requireActive(agent);
        return desk(agent);
    }

    @Override
    public Desk any(UUID agencyId) {
        return desk(load(agencyId));
    }

    private static Desk desk(Agency a) {
        if (a.getType() != AgencyType.AGENT) {
            throw notFound();
        }
        return new Desk(a.getId(), a.getSuperPartnerId(), a.getManagerUserId(), a.getCode(), a.getName(),
                a.getCountry());
    }

    @Override
    public Receipt post(Desk desk, UUID actorUserId, String key, String hash, List<Entry> entries) {
        Entry main = entries.getFirst();
        Commissions due = tariffs.commissions(desk.country(), main.type(), main.amountXaf());
        List<Entry> all = new ArrayList<>(entries);
        Stream.of(Entry.of(UvOperationType.COMMISSION, Account.FEES, Account.commissionOf(desk.agencyId()),
                        due.agentXaf(), main.reference()),
                Entry.of(UvOperationType.COMMISSION, Account.FEES, Account.commissionOf(desk.superPartnerId()),
                        due.superPartnerXaf(), main.reference()))
                .forEach(all::add);
        Receipt receipt = ledger.post(actorUserId, key, hash, all);
        if (main.from().equals(Account.floatOf(desk.agencyId()))) {
            warnIfLow(load(desk.agencyId()), receipt, main.amountXaf());
        }
        return receipt;
    }

    /** Prévient une seule fois, au passage sous le seuil. */
    private void warnIfLow(Agency agency, Receipt receipt, long spent) {
        long after = receipt.balances().get(Account.floatOf(agency.getId()));
        long threshold = agency.getLowBalanceThresholdXaf();
        if (after >= threshold || after + spent < threshold) {
            return;
        }
        Stream.of(agency.getManagerUserId(),
                        agency.getSuperPartnerId() == null ? null : load(agency.getSuperPartnerId()).getManagerUserId())
                .filter(java.util.Objects::nonNull)
                .forEach(recipient -> events.publishEvent(new UvEvents.UvBalanceLow(UUID.randomUUID(), recipient,
                        agency.getCode(), after, clock.instant())));
    }
}
