package com.ifrik.kyc.internal;

import com.ifrik.document.DocumentService;
import com.ifrik.document.FilePurpose;
import com.ifrik.document.StoredFileRef;
import com.ifrik.identity.KycStatusProvider;
import com.ifrik.identity.UserDirectory;
import com.ifrik.identity.UserSummary;
import com.ifrik.kyc.CounterKyc;
import com.ifrik.kyc.KycDraft;
import com.ifrik.kyc.KycEvents;
import com.ifrik.kyc.KycFileView;
import com.ifrik.kyc.KycQueries;
import com.ifrik.kyc.KycQueueItem;
import com.ifrik.kyc.KycSearch;
import com.ifrik.kyc.KycService;
import com.ifrik.kyc.KycSide;
import com.ifrik.kyc.KycStatus;
import com.ifrik.kyc.KycSummaryView;
import com.ifrik.shared.Actor;
import com.ifrik.shared.ApiException;
import com.ifrik.shared.BusinessTime;
import com.ifrik.shared.Emails;
import com.ifrik.shared.ErrorCode;
import com.ifrik.shared.FieldIssue;
import com.ifrik.shared.PageResponse;
import com.ifrik.shared.Phones;
import com.ifrik.shared.Reasons;
import com.ifrik.shared.Role;
import com.ifrik.shared.Versions;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class KycServiceImpl implements KycService, CounterKyc, KycQueries, KycStatusProvider {

    static final String STATUS_NOT_SUBMITTED = "NOT_SUBMITTED";
    private static final String ACTOR_YOU = "YOU";
    private static final String ACTOR_IFRIK = "IFRIK";

    private final KycFileRepository files;
    private final KycDocumentRepository documents;
    private final KycConsentRepository consents;
    private final KycStatusHistoryRepository history;
    private final DocumentService documentService;
    private final UserDirectory users;
    private final ApplicationEventPublisher events;
    private final KycProperties properties;
    private final Clock clock;

    KycServiceImpl(KycFileRepository files, KycDocumentRepository documents, KycConsentRepository consents,
            KycStatusHistoryRepository history, DocumentService documentService, UserDirectory users,
            ApplicationEventPublisher events, KycProperties properties, Clock clock) {
        this.files = files;
        this.documents = documents;
        this.consents = consents;
        this.history = history;
        this.documentService = documentService;
        this.users = users;
        this.events = events;
        this.properties = properties;
        this.clock = clock;
    }

    // ---------------------------------------------------------------- client

    @Override
    @Transactional(readOnly = true)
    public KycFileView getMine(Actor actor) {
        requireClient(actor);
        return files.findByUserId(actor.userId()).map(f -> view(f, false)).orElseGet(this::emptyView);
    }

    @Override
    @Transactional
    public KycFileView saveDraft(Actor actor, KycDraft draft) {
        requireClient(actor);
        return view(edit(actor, actor.userId(), null, draft), false);
    }

    /** {@code desk} est vide quand le client remplit lui même son dossier. */
    private KycFile edit(Actor actor, UUID userId, Desk desk, KycDraft draft) {
        KycFile.Details details = validateDraft(draft);
        Instant now = clock.instant();
        Optional<KycFile> existing = files.findByUserId(userId);
        KycFile file;
        if (existing.isEmpty()) {
            file = createDraft(userId, actor, now);
        } else {
            file = existing.get();
            if (draft.version() != null) {
                Versions.check(draft.version(), file.getVersion());
            }
            startEdit(file, actor);
            recordEdit(file, actor, now);
        }
        file.updateDetails(details);
        if (desk != null) {
            file.handleAt(desk.agencyId(), desk.label());
        }
        acceptConsents(file, draft.acceptedConsents(), now);
        return files.saveAndFlush(file);
    }

    /**
     * Vérifie que le dossier est modifiable. Validé avec une pièce expirée, il est d'abord rouvert : les anciennes
     * photos sont remplacées, il faut joindre celles de la nouvelle pièce.
     */
    private void startEdit(KycFile file, Actor actor) {
        if (file.isExpired(BusinessTime.today(clock))) {
            Instant now = clock.instant();
            file.reopen();
            documents.findByKycFileIdAndReplacedAtIsNull(file.getId()).forEach(d -> d.markReplaced(now));
            documents.flush();
            record(file, KycStatus.VALIDATED, KycStatus.DRAFT, actor.userId(), "Pièce d'identité expirée.", now);
        }
        KycTransitions.next(file.getStatus(), KycAction.EDIT, actor.role());
    }

    private void recordEdit(KycFile file, Actor actor, Instant now) {
        record(file, file.getStatus(), file.getStatus(), actor.userId(), null, now);
    }

    @Override
    @Transactional
    public KycFileView uploadDocument(Actor actor, KycSide side, String originalName, byte[] content) {
        requireClient(actor);
        return view(addDocument(actor, actor.userId(), side, originalName, content), false);
    }

    private KycFile addDocument(Actor actor, UUID userId, KycSide side, String originalName, byte[] content) {
        if (side == null) {
            throw ApiException.validation("side", "Indiquez la face de la pièce : FRONT ou BACK.");
        }
        Instant now = clock.instant();
        KycFile file = files.findByUserId(userId).orElseGet(() -> createDraft(userId, actor, now));
        startEdit(file, actor);
        StoredFileRef stored = documentService.store(userId, FilePurpose.KYC_DOCUMENT, originalName, content);
        documents.findByKycFileIdAndSideAndReplacedAtIsNull(file.getId(), side).ifPresent(old -> {
            old.markReplaced(now);
            documents.saveAndFlush(old);
        });
        documents.saveAndFlush(new KycDocument(file.getId(), side, stored.id(), now));
        recordEdit(file, actor, now);
        return file;
    }

    @Override
    @Transactional
    public KycFileView removeDocument(Actor actor, UUID documentId) {
        requireClient(actor);
        KycFile file = files.findByUserId(actor.userId())
                .orElseThrow(() -> ApiException.notFound("Pièce introuvable."));
        KycDocument document = documents.findById(documentId)
                .filter(d -> d.getKycFileId().equals(file.getId()) && d.isActive())
                .orElseThrow(() -> ApiException.notFound("Pièce introuvable."));
        KycStatus from = file.getStatus();
        KycTransitions.next(from, KycAction.EDIT, actor.role());
        Instant now = clock.instant();
        document.markReplaced(now);
        documents.saveAndFlush(document);
        record(file, from, from, actor.userId(), null, now);
        return view(file, false);
    }

    @Override
    @Transactional
    public KycFileView submit(Actor actor, Long version) {
        requireClient(actor);
        KycFile file = files.findByUserId(actor.userId()).orElseThrow(() -> new ApiException(
                ErrorCode.INVALID_STATUS_TRANSITION, "Enregistrez d'abord votre dossier avant de le soumettre."));
        file.clearCheck();
        submitFile(actor, file, version, false, null);
        return view(file, false);
    }

    private void submitFile(Actor actor, KycFile file, Long version, boolean counter, String message) {
        Versions.check(version, file.getVersion());
        KycStatus from = file.getStatus();
        KycTransitions.next(from, KycAction.SUBMIT, actor.role());
        List<FieldIssue> issues = completenessIssues(file, counter);
        if (!issues.isEmpty()) {
            throw new ApiException(ErrorCode.KYC_INCOMPLETE,
                    "Le dossier est incomplet : corrigez les points indiqués puis soumettez-le à nouveau.", issues);
        }
        Instant now = clock.instant();
        file.submit(now);
        record(file, from, KycStatus.SUBMITTED, actor.userId(), message, now);
        files.saveAndFlush(file);
        events.publishEvent(new KycEvents.KycSubmitted(UUID.randomUUID(), file.getId(), file.getUserId(), now));
    }

    // ---------------------------------------------------------------- guichet

    @Override
    @Transactional(readOnly = true)
    public KycFileView find(UUID clientUserId) {
        return files.findByUserId(clientUserId).map(f -> view(f, true)).orElseGet(this::emptyView);
    }

    @Override
    @Transactional
    public KycFileView save(Desk desk, UUID clientUserId, KycDraft draft) {
        return view(edit(desk.actor(), clientUserId, desk, draft), true);
    }

    @Override
    @Transactional
    public KycFileView uploadDocument(Desk desk, UUID clientUserId, KycSide side, String originalName,
            byte[] content) {
        KycFile file = addDocument(desk.actor(), clientUserId, side, originalName, content);
        file.handleAt(desk.agencyId(), desk.label());
        return view(files.saveAndFlush(file), true);
    }

    @Override
    @Transactional
    public KycFileView check(Desk desk, UUID clientUserId, Long version, String note) {
        KycFile file = files.findByUserId(clientUserId).orElseThrow(() -> new ApiException(
                ErrorCode.INVALID_STATUS_TRANSITION, "Remplissez d'abord la fiche du client."));
        file.handleAt(desk.agencyId(), desk.label());
        file.check(desk.actor().userId(), clock.instant(), Reasons.optional(note));
        submitFile(desk.actor(), file, version, true, "Identité contrôlée au guichet : " + desk.label());
        return view(file, true);
    }

    @Override
    @Transactional(readOnly = true)
    public List<UUID> clientsByIdNumber(String idNumber) {
        return files.findUserIdsByIdNumber(idNumber.strip());
    }

    @Override
    @Transactional(readOnly = true)
    public List<UUID> clientsByName(UUID agencyId, String name, int limit) {
        String escaped = name.strip().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%")
                .replace("_", "\\_");
        return files.findUserIdsByAgencyAndName(agencyId, "%" + escaped + "%", PageRequest.of(0, limit));
    }

    // ---------------------------------------------------------------- agence habilitée

    @Override
    @Transactional(readOnly = true)
    public PageResponse<KycSummaryView> search(Set<UUID> agencyIds, List<KycStatus> statuses, Pageable pageable) {
        Specification<KycFile> spec = (root, q, cb) -> cb.and(cb.isNotNull(root.get("checkedAt")),
                root.get("counterAgencyId").in(agencyIds));
        return summaries(spec.and(withStatus(statuses)), pageable);
    }

    @Override
    @Transactional(readOnly = true)
    public KycFileView get(Set<UUID> agencyIds, UUID kycFileId) {
        return view(loadReviewable(agencyIds, kycFileId), true);
    }

    @Override
    @Transactional
    public KycFileView validate(Actor actor, Set<UUID> agencyIds, UUID kycFileId, Long version) {
        return validate(actor, loadReviewable(agencyIds, kycFileId), version);
    }

    @Override
    @Transactional
    public KycFileView requestComplement(Actor actor, Set<UUID> agencyIds, UUID kycFileId, Long version,
            String reason) {
        return requestComplement(actor, loadReviewable(agencyIds, kycFileId), version, reason);
    }

    @Override
    @Transactional
    public KycFileView reject(Actor actor, Set<UUID> agencyIds, UUID kycFileId, Long version, String reason) {
        return reject(actor, loadReviewable(agencyIds, kycFileId), version, reason);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isReviewable(Set<UUID> agencyIds, UUID storedFileId) {
        return !agencyIds.isEmpty() && documents.existsForAgencies(storedFileId, agencyIds);
    }

    private KycFile loadReviewable(Set<UUID> agencyIds, UUID kycFileId) {
        return files.findById(kycFileId)
                .filter(f -> f.getCheckedAt() != null && agencyIds.contains(f.getCounterAgencyId()))
                .orElseThrow(() -> ApiException.notFound("Dossier KYC introuvable."));
    }

    // ---------------------------------------------------------------- opérateur

    @Override
    @Transactional(readOnly = true)
    public PageResponse<KycSummaryView> search(KycSearch search, Pageable pageable) {
        Specification<KycFile> spec = withStatus(search.statuses());
        if (search.submittedFrom() != null) {
            Instant from = BusinessTime.startOfDay(search.submittedFrom());
            spec = spec.and((root, q, cb) -> cb.greaterThanOrEqualTo(root.get("submittedAt"), from));
        }
        if (search.submittedTo() != null) {
            Instant to = BusinessTime.startOfDay(search.submittedTo().plusDays(1));
            spec = spec.and((root, q, cb) -> cb.lessThan(root.get("submittedAt"), to));
        }
        if (search.query() != null && !search.query().isBlank()) {
            String like = "%" + search.query().strip().toLowerCase(Locale.ROOT) + "%";
            spec = spec.and((root, q, cb) -> cb.or(
                    cb.like(cb.lower(root.get("lastName")), like),
                    cb.like(cb.lower(root.get("firstNames")), like),
                    cb.like(cb.lower(root.get("email")), like),
                    cb.like(root.get("phone"), like)));
        }
        return summaries(spec, pageable);
    }

    private static Specification<KycFile> withStatus(List<KycStatus> statuses) {
        return (root, q, cb) -> statuses == null || statuses.isEmpty() ? cb.conjunction()
                : root.get("status").in(statuses);
    }

    private PageResponse<KycSummaryView> summaries(Specification<KycFile> spec, Pageable pageable) {
        return PageResponse.of(files.findAll(spec, pageable), f -> new KycSummaryView(f.getId(), f.getUserId(),
                f.getStatus(), f.getLastName(), f.getFirstNames(), f.getPhone(), f.getEmail(), f.getResidenceCountry(),
                f.getSubmittedAt(), f.getCreatedAt(), f.getUpdatedAt(), f.getVersion()));
    }

    @Override
    @Transactional(readOnly = true)
    public KycFileView getForStaff(UUID kycFileId) {
        return view(load(kycFileId), true);
    }

    @Override
    @Transactional
    public KycFileView validate(Actor actor, UUID kycFileId, Long version) {
        return validate(actor, loadForStaff(actor, kycFileId), version);
    }

    private KycFileView validate(Actor actor, KycFile file, Long version) {
        decide(actor, file, version, KycAction.VALIDATE, null);
        events.publishEvent(new KycEvents.KycValidated(UUID.randomUUID(), file.getId(), file.getUserId(),
                file.getDecidedAt()));
        return view(file, true);
    }

    @Override
    @Transactional
    public KycFileView requestComplement(Actor actor, UUID kycFileId, Long version, String reason) {
        return requestComplement(actor, loadForStaff(actor, kycFileId), version, reason);
    }

    private KycFileView requestComplement(Actor actor, KycFile file, Long version, String reason) {
        decide(actor, file, version, KycAction.REQUEST_COMPLEMENT, reason);
        events.publishEvent(new KycEvents.KycComplementRequested(UUID.randomUUID(), file.getId(), file.getUserId(),
                file.getStatusReason(), file.getDecidedAt()));
        return view(file, true);
    }

    @Override
    @Transactional
    public KycFileView reject(Actor actor, UUID kycFileId, Long version, String reason) {
        return reject(actor, loadForStaff(actor, kycFileId), version, reason);
    }

    private KycFileView reject(Actor actor, KycFile file, Long version, String reason) {
        decide(actor, file, version, KycAction.REJECT, reason);
        events.publishEvent(new KycEvents.KycRejected(UUID.randomUUID(), file.getId(), file.getUserId(),
                file.getStatusReason(), file.getDecidedAt()));
        return view(file, true);
    }

    private KycFile loadForStaff(Actor actor, UUID kycFileId) {
        if (!actor.isStaff()) {
            throw new ApiException(ErrorCode.ACCESS_DENIED);
        }
        return load(kycFileId);
    }

    /** Décision d'IFRIK ou d'une agence habilitée ; l'appelant a vérifié ce droit en chargeant le dossier. */
    private void decide(Actor actor, KycFile file, Long version, KycAction action, String rawReason) {
        if (actor.userId().equals(file.getCheckedBy())) {
            throw new ApiException(ErrorCode.ACCESS_DENIED,
                    "Vous avez contrôlé cette identité : une autre personne doit décider du dossier.");
        }
        Versions.check(version, file.getVersion());
        KycStatus from = file.getStatus();
        KycStatus to = KycTransitions.next(from, action, true);
        String reason = action == KycAction.VALIDATE ? Reasons.optional(rawReason) : Reasons.required(rawReason);
        Instant now = clock.instant();
        file.decide(to, actor.userId(), now, reason);
        record(file, from, to, actor.userId(), reason, now);
        files.saveAndFlush(file);
    }

    // ---------------------------------------------------------------- lectures publiques

    @Override
    @Transactional(readOnly = true)
    public boolean isValidated(UUID userId) {
        return files.existsByUserIdAndStatusAndIdExpiryDateAfter(userId, KycStatus.VALIDATED,
                BusinessTime.today(clock));
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isExpired(UUID userId) {
        return files.findByUserId(userId).filter(f -> f.isExpired(BusinessTime.today(clock))).isPresent();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<KycStatus> statusOf(UUID userId) {
        return files.findByUserId(userId).map(KycFile::getStatus);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<String> kycStatusOf(UUID userId) {
        return statusOf(userId).map(Enum::name);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, KycStatus> statusesOf(Collection<UUID> userIds) {
        if (userIds.isEmpty()) {
            return Map.of();
        }
        return files.findByUserIdIn(userIds).stream()
                .collect(Collectors.toMap(KycFile::getUserId, KycFile::getStatus));
    }

    @Override
    @Transactional(readOnly = true)
    public Map<KycStatus, Long> countByStatus() {
        Map<KycStatus, Long> counts = new EnumMap<>(KycStatus.class);
        for (KycStatus s : KycStatus.values()) {
            counts.put(s, 0L);
        }
        for (Object[] row : files.countGroupedByStatus()) {
            counts.put((KycStatus) row[0], (Long) row[1]);
        }
        return counts;
    }

    @Override
    @Transactional(readOnly = true)
    public List<KycQueueItem> oldestSubmitted(int limit) {
        return files.findByStatusOrderBySubmittedAtAsc(KycStatus.SUBMITTED, PageRequest.of(0, Math.max(1, limit)))
                .stream()
                .map(f -> new KycQueueItem(f.getId(), f.getUserId(), f.getLastName(), f.getFirstNames(),
                        f.getSubmittedAt()))
                .toList();
    }

    // ---------------------------------------------------------------- outils

    private static void requireClient(Actor actor) {
        if (actor.role() != Role.CLIENT) {
            throw new ApiException(ErrorCode.ACCESS_DENIED);
        }
    }

    private KycFile load(UUID id) {
        return files.findById(id).orElseThrow(() -> ApiException.notFound("Dossier KYC introuvable."));
    }

    private KycFile createDraft(UUID userId, Actor actor, Instant now) {
        KycFile file = files.saveAndFlush(new KycFile(userId));
        record(file, null, KycStatus.DRAFT, actor.userId(), null, now);
        return file;
    }

    private void record(KycFile file, KycStatus from, KycStatus to, UUID actorId, String reason, Instant now) {
        history.save(new KycStatusHistory(file.getId(), from, to, actorId, reason, now));
    }

    private void acceptConsents(KycFile file, List<KycDraft.ConsentAcceptance> accepted, Instant now) {
        if (accepted == null) {
            return;
        }
        Set<String> known = properties.requiredConsents().stream().map(c -> c.code() + "@" + c.version())
                .collect(Collectors.toSet());
        for (KycDraft.ConsentAcceptance consent : accepted) {
            if (consent == null || !known.contains(consent.code() + "@" + consent.textVersion())) {
                throw ApiException.validation("acceptedConsents",
                        "Consentement inconnu ou version de texte périmée : rechargez le formulaire.");
            }
            if (!consents.existsByKycFileIdAndCodeAndTextVersion(file.getId(), consent.code(), consent.textVersion())) {
                consents.save(new KycConsent(file.getId(), consent.code(), consent.textVersion(), now));
            }
        }
    }

    private KycFile.Details validateDraft(KycDraft d) {
        List<FieldIssue> issues = new ArrayList<>();
        LocalDate today = BusinessTime.today(clock);
        if (d.profileType() != null && !d.profileType().isBlank() && !"INDIVIDUAL".equals(d.profileType())) {
            issues.add(FieldIssue.invalid("profileType",
                    "Seul le profil particulier (INDIVIDUAL) est ouvert. Le profil entreprise est à venir."));
        }
        if (d.idType() != null && !d.idType().isBlank() && !"CNI".equals(d.idType())) {
            issues.add(FieldIssue.invalid("idType", "Seule la carte nationale d'identité (CNI) est acceptée."));
        }
        String lastName = text(d.lastName(), "lastName", 100, issues);
        String firstNames = text(d.firstNames(), "firstNames", 150, issues);
        String addressLine = text(d.addressLine(), "addressLine", 200, issues);
        String city = text(d.city(), "city", 100, issues);
        String idNumber = text(d.idNumber(), "idNumber", 50, issues);
        String nationality = country(d.nationality(), "nationality", issues);
        String residence = country(d.residenceCountry(), "residenceCountry", issues);
        String phone = blankToNull(Phones.normalize(d.phone()));
        if (phone != null && !Phones.isValid(phone)) {
            issues.add(FieldIssue.invalid("phone", "Numéro invalide : format international attendu (ex. +23566000000)."));
        }
        String email = blankToNull(Emails.normalize(d.email()));
        if (email != null && (email.length() > 254 || !email.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$"))) {
            issues.add(FieldIssue.invalid("email", "Adresse e-mail invalide."));
        }
        if (d.birthDate() != null && d.birthDate().isAfter(today)) {
            issues.add(FieldIssue.invalid("birthDate", "La date de naissance ne peut pas être dans le futur."));
        }
        if (d.idIssueDate() != null && d.idIssueDate().isAfter(today)) {
            issues.add(FieldIssue.invalid("idIssueDate", "La date de délivrance ne peut pas être dans le futur."));
        }
        if (d.idIssueDate() != null && d.idExpiryDate() != null && !d.idExpiryDate().isAfter(d.idIssueDate())) {
            issues.add(FieldIssue.invalid("idExpiryDate", "La date d'expiration doit suivre la date de délivrance."));
        }
        if (!issues.isEmpty()) {
            throw ApiException.validation(issues);
        }
        return new KycFile.Details(lastName, firstNames, d.birthDate(), nationality, residence, phone, email,
                addressLine, city, idNumber, d.idIssueDate(), d.idExpiryDate());
    }

    /** Au guichet, l'agent voit le client : e-mail et adresse ne sont pas exigés. */
    private List<FieldIssue> completenessIssues(KycFile f, boolean counter) {
        List<FieldIssue> issues = new ArrayList<>();
        Map<String, Object> required = new LinkedHashMap<>();
        required.put("lastName", f.getLastName());
        required.put("firstNames", f.getFirstNames());
        required.put("birthDate", f.getBirthDate());
        required.put("nationality", f.getNationality());
        required.put("residenceCountry", f.getResidenceCountry());
        required.put("phone", f.getPhone());
        if (!counter) {
            required.put("email", f.getEmail());
            required.put("addressLine", f.getAddressLine());
            required.put("city", f.getCity());
        }
        required.put("idNumber", f.getIdNumber());
        required.put("idExpiryDate", f.getIdExpiryDate());
        required.forEach((field, value) -> {
            if (value == null) {
                issues.add(FieldIssue.required(field));
            }
        });
        Set<KycSide> sides = new HashSet<>();
        documents.findByKycFileIdOrderByUploadedAtAsc(f.getId()).stream().filter(KycDocument::isActive)
                .forEach(doc -> sides.add(doc.getSide()));
        if (!sides.contains(KycSide.FRONT)) {
            issues.add(new FieldIssue("documents.FRONT", "REQUIRED", "Ajoutez le recto de votre CNI."));
        }
        if (!sides.contains(KycSide.BACK)) {
            issues.add(new FieldIssue("documents.BACK", "REQUIRED", "Ajoutez le verso de votre CNI."));
        }
        LocalDate today = BusinessTime.today(clock);
        if (f.getIdExpiryDate() != null && !f.getIdExpiryDate().isAfter(today)) {
            issues.add(new FieldIssue("idExpiryDate", "EXPIRED", "Votre pièce d'identité est expirée."));
        }
        if (f.getBirthDate() != null && f.getBirthDate().plusYears(18).isAfter(today)) {
            issues.add(new FieldIssue("birthDate", "UNDERAGE", "Vous devez avoir 18 ans révolus."));
        }
        Set<String> accepted = consents.findByKycFileIdOrderByAcceptedAtAsc(f.getId()).stream()
                .map(c -> c.getCode() + "@" + c.getTextVersion()).collect(Collectors.toSet());
        for (KycProperties.RequiredConsent consent : properties.requiredConsents()) {
            if (!accepted.contains(consent.code() + "@" + consent.version())) {
                issues.add(new FieldIssue("consents." + consent.code(), "REQUIRED", "Ce consentement est obligatoire."));
            }
        }
        return issues;
    }

    private KycFileView emptyView() {
        return new KycFileView(null, STATUS_NOT_SUBMITTED, null, "INDIVIDUAL", null, null, null, null, null, null,
                null, null, null, "CNI", null, null, null, List.of(), List.of(), requiredConsents(), List.of(), true,
                false, null, null, null, null, null, null, null, null, List.of());
    }

    private List<KycFileView.RequiredConsent> requiredConsents() {
        return properties.requiredConsents().stream()
                .map(c -> new KycFileView.RequiredConsent(c.code(), c.version())).toList();
    }

    private KycFileView view(KycFile f, boolean staff) {
        List<KycDocument> docs = documents.findByKycFileIdOrderByUploadedAtAsc(f.getId());
        Map<UUID, StoredFileRef> stored = new LinkedHashMap<>();
        for (KycDocument d : docs) {
            documentService.find(d.getStoredFileId()).ifPresent(ref -> stored.put(d.getStoredFileId(), ref));
        }
        List<KycFileView.Document> documentViews = docs.stream()
                .filter(d -> staff || d.isActive())
                .map(d -> {
                    StoredFileRef ref = stored.get(d.getStoredFileId());
                    return new KycFileView.Document(d.getId(), d.getSide(), d.getStoredFileId(),
                            ref == null ? null : ref.originalName(), ref == null ? null : ref.contentType(),
                            ref == null ? 0 : ref.sizeBytes(), d.getUploadedAt(), d.getReplacedAt());
                })
                .toList();
        List<KycFileView.Consent> consentViews = consents.findByKycFileIdOrderByAcceptedAtAsc(f.getId()).stream()
                .map(c -> new KycFileView.Consent(c.getCode(), c.getTextVersion(), c.getAcceptedAt())).toList();
        List<KycStatusHistory> entries = history.findByKycFileIdOrderByIdAsc(f.getId());
        // L'agent qui contrôle et l'auteur de la décision ont chacun leur entrée dans l'historique.
        Map<UUID, UserSummary> actors = staff
                ? users.findAll(entries.stream().map(KycStatusHistory::getActorUserId).filter(java.util.Objects::nonNull)
                        .collect(Collectors.toSet()))
                : Map.of();
        List<KycFileView.HistoryEntry> historyViews = entries.stream().map(h -> {
            String actor = f.getUserId().equals(h.getActorUserId()) ? ACTOR_YOU : ACTOR_IFRIK;
            UserSummary who = staff && h.getActorUserId() != null ? actors.get(h.getActorUserId()) : null;
            return new KycFileView.HistoryEntry(h.getId(), name(h.getFromStatus()), h.getToStatus().name(),
                    h.getReason(), actor, staff ? h.getActorUserId() : null, who == null ? null : who.displayName(),
                    h.getCreatedAt());
        }).toList();
        boolean expired = f.isExpired(BusinessTime.today(clock));
        KycFileView.Client client = null;
        KycFileView.CounterCheck check = null;
        List<String> actions;
        if (staff) {
            client = users.find(f.getUserId())
                    .map(u -> new KycFileView.Client(u.id(), u.displayName(), u.email(), u.phone()))
                    .orElse(new KycFileView.Client(f.getUserId(), null, null, null));
            check = f.getCheckedAt() == null ? null
                    : new KycFileView.CounterCheck(f.getCounterAgencyId(), f.getCounterAgencyLabel(), f.getCheckedBy(),
                            displayName(actors, f.getCheckedBy()), f.getCheckedAt(), f.getCheckNote());
            actions = KycTransitions.allowedActions(f.getStatus(), Role.OPERATOR);
        } else {
            actions = expired ? List.of(KycAction.EDIT.name())
                    : KycTransitions.allowedActions(f.getStatus(), Role.CLIENT);
        }
        boolean editable = expired || KycTransitions.allowed(f.getStatus(), KycAction.EDIT, Role.CLIENT);
        return new KycFileView(f.getId(), f.getStatus().name(), f.getStatusReason(), f.getProfileType(),
                f.getLastName(), f.getFirstNames(), f.getBirthDate(), f.getNationality(), f.getResidenceCountry(),
                f.getPhone(), f.getEmail(), f.getAddressLine(), f.getCity(), f.getIdType(), f.getIdNumber(),
                f.getIdIssueDate(), f.getIdExpiryDate(), documentViews, consentViews, requiredConsents(), historyViews,
                editable, expired, f.getSubmittedAt(), f.getDecidedAt(), displayName(actors, f.getDecidedBy()), check,
                f.getCreatedAt(), f.getUpdatedAt(), f.getVersion(),
                client, actions);
    }

    /** Vide côté client, qui ne voit jamais le nom de l'opérateur. */
    private static String displayName(Map<UUID, UserSummary> people, UUID userId) {
        return userId == null || !people.containsKey(userId) ? null : people.get(userId).displayName();
    }

    private static String name(KycStatus status) {
        return status == null ? null : status.name();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }

    private static String text(String value, String field, int max, List<FieldIssue> issues) {
        String s = value == null ? null : value.strip();
        if (s == null || s.isEmpty()) {
            return null;
        }
        if (s.length() > max) {
            issues.add(FieldIssue.invalid(field, max + " caractères au plus."));
        }
        return s;
    }

    private static String country(String value, String field, List<FieldIssue> issues) {
        String s = blankToNull(value == null ? null : value.strip().toUpperCase(Locale.ROOT));
        if (s != null && !s.matches("^[A-Z]{2}$")) {
            issues.add(FieldIssue.invalid(field, "Code pays ISO à deux lettres attendu (ex. TD, CM)."));
        }
        return s;
    }
}
