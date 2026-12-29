package com.ifrik.counter.internal;

import com.ifrik.agency.AgentDesk;
import com.ifrik.collection.CollectionCatalog;
import com.ifrik.identity.UserDirectory;
import com.ifrik.identity.UserSummary;
import com.ifrik.kyc.CounterKyc;
import com.ifrik.kyc.KycDraft;
import com.ifrik.kyc.KycFileView;
import com.ifrik.kyc.KycQueries;
import com.ifrik.kyc.KycSide;
import com.ifrik.kyc.KycStatus;
import com.ifrik.shared.Actor;
import com.ifrik.shared.ApiException;
import com.ifrik.shared.ErrorCode;
import com.ifrik.shared.Role;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Fiche client et KYC manuel. Toute action exige un agent actif, dont le super partenaire est actif aussi. */
@Service
class CounterClients {

    private static final int MAX_RESULTS = 20;
    private static final int MIN_QUERY_LENGTH = 3;

    record Match(UUID id, String displayName, String phone, String kycStatus) {
    }

    private final AgentDesk desks;
    private final UserDirectory users;
    private final CounterKyc kyc;
    private final KycQueries kycStatuses;
    private final CollectionCatalog catalog;

    CounterClients(AgentDesk desks, UserDirectory users, CounterKyc kyc, KycQueries kycStatuses,
            CollectionCatalog catalog) {
        this.desks = desks;
        this.users = users;
        this.kyc = kyc;
        this.kycStatuses = kycStatuses;
        this.catalog = catalog;
    }

    /**
     * Le KYC n'étant fait qu'une fois, un client d'une autre agence doit être retrouvé, mais seulement par son
     * téléphone ou son numéro de pièce exacts. Par nom, l'agent ne cherche que parmi les clients de son agence.
     */
    @Transactional(readOnly = true)
    public List<Match> search(Actor actor, String query) {
        AgentDesk.Desk desk = desks.mine(actor);
        String text = query == null ? "" : query.strip();
        if (text.length() < MIN_QUERY_LENGTH) {
            throw ApiException.validation("q", "Saisissez au moins " + MIN_QUERY_LENGTH
                    + " caractères : téléphone, numéro de pièce ou nom.");
        }
        Set<UUID> ids = new LinkedHashSet<>();
        byPhone(text, desk.country()).ifPresent(u -> ids.add(u.id()));
        ids.addAll(kyc.clientsByIdNumber(text));
        ids.addAll(kyc.clientsByName(desk.agencyId(), text, MAX_RESULTS));
        Map<UUID, UserSummary> found = users.findAll(ids);
        Map<UUID, KycStatus> statuses = kycStatuses.statusesOf(ids);
        return ids.stream().map(found::get).filter(Objects::nonNull).limit(MAX_RESULTS)
                .map(u -> new Match(u.id(), u.displayName(), u.phone(),
                        statuses.containsKey(u.id()) ? statuses.get(u.id()).name() : "NOT_SUBMITTED"))
                .toList();
    }

    /** Accepte aussi le numéro sans « + », ou local, complété avec l'indicatif du pays de l'agence. */
    private Optional<UserSummary> byPhone(String text, String country) {
        return users.findByPhone(text)
                .or(() -> users.findByPhone("+" + text))
                .or(() -> catalog.country(country).flatMap(c -> users.findByPhone(c.phonePrefix() + text)))
                .filter(u -> u.role() == Role.CLIENT);
    }

    @Transactional(readOnly = true)
    public ClientCard get(Actor actor, UUID clientId) {
        desks.mine(actor);
        return card(client(clientId));
    }

    @Transactional
    public ClientCard create(Actor actor, String phone, KycDraft identity) {
        CounterKyc.Desk desk = desk(actor);
        UserSummary client = users.createCounterClient(phone, fullName(identity), actor.userId());
        return ClientCard.of(client, kyc.save(desk, client.id(), withPhone(identity, client)));
    }

    @Transactional
    public ClientCard update(Actor actor, UUID clientId, KycDraft identity) {
        CounterKyc.Desk desk = desk(actor);
        UserSummary client = active(clientId);
        KycFileView file = kyc.save(desk, clientId, withPhone(identity, client));
        return ClientCard.of(users.renameCounterClient(clientId, fullName(identity)), file);
    }

    private static String fullName(KycDraft identity) {
        String name = identity.firstNames().strip() + " " + identity.lastName().strip();
        return name.substring(0, Math.min(name.length(), 120)).strip();
    }

    @Transactional
    public ClientCard attach(Actor actor, UUID clientId, KycSide side, String fileName, byte[] content) {
        CounterKyc.Desk desk = desk(actor);
        UserSummary client = active(clientId);
        return ClientCard.of(client, kyc.uploadDocument(desk, clientId, side, fileName, content));
    }

    @Transactional
    public ClientCard check(Actor actor, UUID clientId, Long version, String note) {
        CounterKyc.Desk desk = desk(actor);
        UserSummary client = active(clientId);
        return ClientCard.of(client, kyc.check(desk, clientId, version, note));
    }

    private CounterKyc.Desk desk(Actor actor) {
        AgentDesk.Desk desk = desks.mine(actor);
        return new CounterKyc.Desk(actor, desk.agencyId(), desk.code() + " " + desk.name());
    }

    private UserSummary client(UUID id) {
        return users.find(id).filter(u -> u.role() == Role.CLIENT)
                .orElseThrow(() -> ApiException.notFound("Client introuvable."));
    }

    /** Un client désactivé par IFRIK ne peut plus être servi au guichet. */
    UserSummary active(UUID id) {
        UserSummary client = client(id);
        if (!client.enabled()) {
            throw new ApiException(ErrorCode.ACCESS_DENIED, "Ce client a été désactivé par IFRIK.");
        }
        return client;
    }

    private ClientCard card(UserSummary client) {
        return ClientCard.of(client, kyc.find(client.id()));
    }

    /** Le téléphone identifie le client : il vient toujours de son compte, jamais du formulaire. */
    private static KycDraft withPhone(KycDraft d, UserSummary client) {
        String email = d.email() == null || d.email().isBlank() ? client.email() : d.email();
        return new KycDraft(d.profileType(), d.lastName(), d.firstNames(), d.birthDate(), d.nationality(),
                d.residenceCountry(), client.phone(), email, d.addressLine(), d.city(), d.idType(), d.idNumber(),
                d.idIssueDate(), d.idExpiryDate(), d.acceptedConsents(), d.version());
    }
}
