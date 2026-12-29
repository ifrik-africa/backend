package com.ifrik.transfer.internal;

import com.ifrik.collection.CollectionCatalog;
import com.ifrik.collection.CollectionPointView;
import com.ifrik.collection.CountryView;
import com.ifrik.collection.PayoutMethod;
import com.ifrik.collection.Quote;
import com.ifrik.document.DocumentService;
import com.ifrik.document.FilePurpose;
import com.ifrik.document.StoredFileRef;
import com.ifrik.identity.UserDirectory;
import com.ifrik.identity.UserSummary;
import com.ifrik.kyc.KycQueries;
import com.ifrik.shared.Actor;
import com.ifrik.shared.ApiException;
import com.ifrik.shared.BusinessTime;
import com.ifrik.shared.Canonical;
import com.ifrik.shared.DataConstraints;
import com.ifrik.shared.ErrorCode;
import com.ifrik.shared.FieldIssue;
import com.ifrik.shared.Hashing;
import com.ifrik.shared.PageResponse;
import com.ifrik.shared.Phones;
import com.ifrik.shared.Reasons;
import com.ifrik.shared.Role;
import com.ifrik.shared.Versions;
import com.ifrik.transfer.AgencyTransfers;
import com.ifrik.transfer.CommentView;
import com.ifrik.transfer.CreationResult;
import com.ifrik.transfer.DepositProofCommand;
import com.ifrik.transfer.DepositProofStatus;
import com.ifrik.transfer.DepositProofView;
import com.ifrik.transfer.DepositQueueItem;
import com.ifrik.transfer.NewTransfer;
import com.ifrik.transfer.ReceiptView;
import com.ifrik.transfer.TransferDepositInstructions;
import com.ifrik.transfer.TransferEvents;
import com.ifrik.transfer.TransferQueries;
import com.ifrik.transfer.TransferSearch;
import com.ifrik.transfer.TransferService;
import com.ifrik.transfer.TransferStatus;
import com.ifrik.transfer.TransferSummaryView;
import com.ifrik.transfer.TransferView;
import jakarta.persistence.criteria.Predicate;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
class TransferServiceImpl implements TransferService, TransferQueries {

    private static final Pattern IDEMPOTENCY_KEY = Pattern.compile("^[\\x21-\\x7E]{1,64}$");
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int MAX_COMMENT_LENGTH = 2000;
    private static final int MAX_QUERY_MATCHING_USERS = 200;

    private final TransferRepository transfers;
    private final DepositProofRepository proofs;
    private final TransferLogRepository journal;
    private final CollectionCatalog catalog;
    private final KycQueries kyc;
    private final DocumentService documents;
    private final UserDirectory users;
    private final ApplicationEventPublisher events;
    private final TransferProperties properties;
    private final Clock clock;
    private final TransactionTemplate writeTx;
    private final TransactionTemplate readTx;

    TransferServiceImpl(TransferRepository transfers, DepositProofRepository proofs, TransferLogRepository journal,
            CollectionCatalog catalog, KycQueries kyc, DocumentService documents, UserDirectory users,
            ApplicationEventPublisher events, TransferProperties properties, Clock clock,
            PlatformTransactionManager transactionManager) {
        this.transfers = transfers;
        this.proofs = proofs;
        this.journal = journal;
        this.catalog = catalog;
        this.kyc = kyc;
        this.documents = documents;
        this.users = users;
        this.events = events;
        this.properties = properties;
        this.clock = clock;
        this.writeTx = new TransactionTemplate(transactionManager);
        this.readTx = new TransactionTemplate(transactionManager);
        this.readTx.setReadOnly(true);
    }

    // ---------------------------------------------------------------- client : devis et création

    @Override
    @Transactional(readOnly = true)
    public Quote quote(Actor actor, String originCountry, String destinationCountry, Long amountXaf) {
        requireClient(actor);
        return quoteFor(actor.userId(), originCountry, destinationCountry, amountXaf);
    }

    /** Devis pour un client donné, partagé avec le guichet. */
    @Transactional(readOnly = true)
    public Quote quoteFor(UUID clientUserId, String originCountry, String destinationCountry, Long amountXaf) {
        requireKycValidated(clientUserId);
        List<FieldIssue> issues = new ArrayList<>();
        String origin = country(originCountry, "originCountry", issues);
        String destination = country(destinationCountry, "destinationCountry", issues);
        if (amountXaf == null) {
            issues.add(FieldIssue.required("amountXaf"));
        }
        if (!issues.isEmpty()) {
            throw ApiException.validation(issues);
        }
        checkAmount(amountXaf);
        return catalog.quote(origin, destination, amountXaf);
    }

    /** Requête de création nettoyée, base de l'empreinte d'idempotence. */
    private record CreateInput(String origin, String destination, long amount, long expectedTotal, String purpose,
            String fullName, String phone, PayoutMethod method, Map<String, Object> details) {

        String hash() {
            return Hashing.sha256(Canonical.of(origin, destination, amount, expectedTotal, purpose, fullName, phone,
                    method, details));
        }
    }

    /** Qui crée le transfert, et pour quel client. {@code desk} est vide quand le client le crée lui même. */
    record Author(Actor actor, UUID clientUserId, AgencyTransfers.Desk desk) {
    }

    @Override
    public CreationResult<TransferView> create(Actor actor, NewTransfer request, String rawIdempotencyKey) {
        requireClient(actor);
        return createFor(new Author(actor, actor.userId(), null), request, rawIdempotencyKey, t -> view(t, false));
    }

    /** Création partagée avec le guichet ; {@code view} est appelée dans la transaction. */
    public <V> CreationResult<V> createFor(Author author, NewTransfer request, String rawIdempotencyKey,
            Function<Transfer, V> view) {
        String key = idempotencyKey(rawIdempotencyKey);
        requireKycValidated(author.clientUserId());
        CreateInput input = validateCreate(request);
        String hash = key == null ? null : input.hash();
        if (key != null) {
            Optional<CreationResult<V>> replay = inReadTx(() -> findCreationReplay(author, key, hash, view));
            if (replay.isPresent()) {
                return replay.get();
            }
        }
        try {
            return Objects.requireNonNull(writeTx.execute(status -> doCreate(author, input, key, hash, view)));
        } catch (DataIntegrityViolationException e) {
            // Deux requêtes identiques simultanées : la contrainte unique a arrêté la seconde (ADR 0002, étape 3).
            if (key != null && DataConstraints.isViolation(e, "uq_transfer_idempotency")) {
                return inReadTx(() -> findCreationReplay(author, key, hash, view)).orElseThrow(() -> e);
            }
            throw e;
        }
    }

    private <V> Optional<CreationResult<V>> findCreationReplay(Author author, String key, String hash,
            Function<Transfer, V> view) {
        return transfers.findBySenderUserIdAndIdempotencyKey(author.clientUserId(), key).map(existing -> {
            if (!Objects.equals(existing.getIdempotencyRequestHash(), hash)
                    || !Objects.equals(existing.getCreatedByAgencyId(), agencyOf(author))) {
                throw new ApiException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
            }
            return new CreationResult<>(view.apply(existing), false);
        });
    }

    private static UUID agencyOf(Author author) {
        return author.desk() == null ? null : author.desk().agencyId();
    }

    private <V> CreationResult<V> doCreate(Author author, CreateInput in, String key, String hash,
            Function<Transfer, V> view) {
        Quote quote = catalog.quote(in.origin(), in.destination(), in.amount());
        CountryView destination = catalog.country(in.destination())
                .orElseThrow(() -> new ApiException(ErrorCode.CORRIDOR_NOT_AVAILABLE));
        if (!in.phone().startsWith(destination.phonePrefix())) {
            throw ApiException.validation("beneficiary.phone", "Le numéro du bénéficiaire doit commencer par l'indicatif "
                    + destination.phonePrefix() + " (" + destination.name() + ").");
        }
        Map<String, Object> details = catalog.validatePayout(in.destination(), in.method(), in.details());
        if (quote.totalXaf() != in.expectedTotal()) {
            throw new ApiException(ErrorCode.QUOTE_CHANGED).with("quote", quote);
        }
        String reference = "%s-%04d".formatted(properties.referencePrefix(), transfers.nextReferenceNumber());
        Transfer transfer = new Transfer(UUID.randomUUID(), reference, author.clientUserId(),
                new Transfer.Frozen(in.origin(), in.destination(), in.amount(), quote.feeRateBp(), quote.feeXaf(),
                        quote.totalXaf(), in.method(), in.fullName(), in.phone(), details,
                        in.method() == PayoutMethod.CASH_PICKUP ? newPickupCode() : null, in.purpose(),
                        agencyOf(author)),
                key, hash);
        transfers.saveAndFlush(transfer);
        Instant now = clock.instant();
        log(transfer, TransferLogEntry.Type.CREATED, null, TransferStatus.PENDING_DEPOSIT, author.actor().userId(),
                author.desk() == null ? null : "Demande saisie à l'agence " + author.desk().label(),
                TransferLogEntry.Visibility.CLIENT, now);
        events.publishEvent(new TransferEvents.TransferCreated(UUID.randomUUID(), transfer.getId(), reference,
                author.clientUserId(), transfer.getAmountXaf(), now));
        return new CreationResult<>(view.apply(transfer), true);
    }

    private static String newPickupCode() {
        return "%08d".formatted(RANDOM.nextInt(100_000_000));
    }

    private CreateInput validateCreate(NewTransfer request) {
        if (request == null) {
            throw ApiException.validation("body", "Le corps de la requête est obligatoire.");
        }
        List<FieldIssue> issues = new ArrayList<>();
        String origin = country(request.originCountry(), "originCountry", issues);
        String destination = country(request.destinationCountry(), "destinationCountry", issues);
        if (request.amountXaf() == null) {
            issues.add(FieldIssue.required("amountXaf"));
        }
        if (request.expectedTotalXaf() == null) {
            issues.add(FieldIssue.required("expectedTotalXaf"));
        }
        String purpose = blankToNull(request.purpose() == null ? null : request.purpose().strip().replaceAll("\\s+", " "));
        if (purpose != null && (purpose.length() < 3 || purpose.length() > 200)) {
            issues.add(FieldIssue.invalid("purpose", "Entre 3 et 200 caractères."));
        }
        NewTransfer.Beneficiary b = request.beneficiary();
        String fullName = null;
        String phone = null;
        Map<String, Object> details = Map.of();
        if (b == null) {
            issues.add(FieldIssue.required("beneficiary"));
        } else {
            fullName = b.fullName() == null ? null : b.fullName().strip().replaceAll("\\s+", " ");
            if (fullName == null || fullName.isEmpty()) {
                issues.add(FieldIssue.required("beneficiary.fullName"));
            } else if (fullName.length() < 2 || fullName.length() > 150) {
                issues.add(FieldIssue.invalid("beneficiary.fullName", "Entre 2 et 150 caractères."));
            }
            phone = Phones.normalize(b.phone());
            if (phone == null || phone.isEmpty()) {
                issues.add(FieldIssue.required("beneficiary.phone"));
            } else if (!Phones.isValid(phone)) {
                issues.add(FieldIssue.invalid("beneficiary.phone",
                        "Numéro au format international attendu (ex. +237690000000)."));
            }
            String beneficiaryCountry = upper(b.country());
            if (beneficiaryCountry != null && destination != null && !beneficiaryCountry.equals(destination)) {
                issues.add(FieldIssue.invalid("beneficiary.country",
                        "Le pays du bénéficiaire doit être le pays de destination."));
            }
            if (b.payoutMethod() == null) {
                issues.add(FieldIssue.required("beneficiary.payoutMethod"));
            }
            details = b.payoutDetails() == null ? Map.of() : b.payoutDetails();
        }
        if (!issues.isEmpty()) {
            throw ApiException.validation(issues);
        }
        checkAmount(request.amountXaf());
        return new CreateInput(origin, destination, request.amountXaf(), request.expectedTotalXaf(), purpose,
                fullName, phone, b.payoutMethod(), details);
    }

    private void checkAmount(long amount) {
        if (amount <= 0 || amount > properties.maxAmount()) {
            throw new ApiException(ErrorCode.AMOUNT_OUT_OF_RANGE,
                    "Le montant doit être compris entre 1 et " + properties.maxAmount() + " XAF.")
                    .with("minAmountXaf", 1)
                    .with("maxAmountXaf", properties.maxAmount());
        }
    }

    // ---------------------------------------------------------------- client : suivi

    @Override
    @Transactional(readOnly = true)
    public PageResponse<TransferSummaryView> listMine(Actor actor, TransferSearch search, Pageable pageable) {
        requireClient(actor);
        Specification<Transfer> spec = filters(search)
                .and((root, q, cb) -> cb.equal(root.get("senderUserId"), actor.userId()));
        String query = blankToNull(search == null ? null : search.query());
        if (query != null) {
            String pattern = likePattern(query);
            spec = spec.and((root, q, cb) -> cb.or(
                    cb.like(cb.lower(root.get("reference")), pattern, '\\'),
                    cb.like(cb.lower(root.get("beneficiaryFullName")), pattern, '\\')));
        }
        return PageResponse.of(transfers.findAll(spec, pageable), t -> summary(t, null));
    }

    @Override
    @Transactional(readOnly = true)
    public TransferView getMine(Actor actor, UUID transferId) {
        requireClient(actor);
        return view(loadOwned(actor, transferId), false);
    }

    @Override
    @Transactional(readOnly = true)
    public TransferDepositInstructions depositInstructions(Actor actor, UUID transferId) {
        requireClient(actor);
        Transfer t = loadOwned(actor, transferId);
        return new TransferDepositInstructions(t.getId(), t.getReference(), t.getStatus(), t.getAmountXaf(),
                t.getFeeXaf(), t.getTotalXaf(), true, catalog.depositInstructions(t.getOriginCountry()));
    }

    // ---------------------------------------------------------------- client : justificatif

    private record ProofInput(long version, LocalDate depositDate, String declaredReference, UUID collectionPointId,
            String originalName, byte[] content) {

        String hash() {
            return Hashing.sha256(Canonical.of(depositDate, declaredReference, collectionPointId,
                    Hashing.sha256(content)));
        }
    }

    @Override
    public CreationResult<TransferView> submitDepositProof(Actor actor, UUID transferId, DepositProofCommand command,
            String rawIdempotencyKey) {
        requireClient(actor);
        String key = idempotencyKey(rawIdempotencyKey);
        ProofInput input = validateProof(command);
        String hash = key == null ? null : input.hash();
        if (key != null) {
            Optional<CreationResult<TransferView>> replay = inReadTx(
                    () -> findProofReplay(actor, transferId, key, hash));
            if (replay.isPresent()) {
                return replay.get();
            }
        }
        try {
            return Objects.requireNonNull(writeTx.execute(status -> doSubmitProof(actor, transferId, input, key, hash)));
        } catch (DataIntegrityViolationException | OptimisticLockingFailureException e) {
            // Envoi concurrent : si c'est la même requête (même clé), on renvoie le justificatif déjà enregistré.
            if (key != null) {
                Optional<CreationResult<TransferView>> replay = inReadTx(
                        () -> findProofReplay(actor, transferId, key, hash));
                if (replay.isPresent()) {
                    return replay.get();
                }
            }
            if (DataConstraints.isViolation(e, "uq_deposit_proof_pending")) {
                throw new ApiException(ErrorCode.CONFLICT,
                        "Un justificatif est déjà en attente de vérification pour ce transfert.");
            }
            throw e;
        }
    }

    private Optional<CreationResult<TransferView>> findProofReplay(Actor actor, UUID transferId, String key,
            String hash) {
        Transfer transfer = loadOwned(actor, transferId);
        return proofs.findByTransferIdAndIdempotencyKey(transfer.getId(), key).map(existing -> {
            if (!Objects.equals(existing.getIdempotencyRequestHash(), hash)) {
                throw new ApiException(ErrorCode.IDEMPOTENCY_KEY_REUSED);
            }
            return new CreationResult<>(view(transfer, false), false);
        });
    }

    private CreationResult<TransferView> doSubmitProof(Actor actor, UUID transferId, ProofInput in, String key,
            String hash) {
        Transfer transfer = loadOwned(actor, transferId);
        Versions.check(in.version(), transfer.getVersion());
        TransferStatus from = transfer.getStatus();
        TransferStatus to = TransferTransitions.next(from, TransferAction.SUBMIT_PROOF, actor.role());
        List<FieldIssue> issues = new ArrayList<>();
        if (in.depositDate().isAfter(BusinessTime.today(clock))) {
            issues.add(FieldIssue.invalid("depositDate", "La date du dépôt ne peut pas être dans le futur."));
        } else if (in.depositDate().isBefore(BusinessTime.dateOf(transfer.getCreatedAt()))) {
            issues.add(FieldIssue.invalid("depositDate",
                    "La date du dépôt ne peut pas précéder la création du transfert."));
        }
        if (in.collectionPointId() != null && catalog.collectionPoint(in.collectionPointId())
                .filter(p -> p.country().equals(transfer.getOriginCountry())).isEmpty()) {
            issues.add(FieldIssue.invalid("collectionPointId", "Point de collecte inconnu pour le pays de départ."));
        }
        if (!issues.isEmpty()) {
            throw ApiException.validation(issues);
        }
        StoredFileRef file = documents.store(actor.userId(), FilePurpose.DEPOSIT_PROOF, in.originalName(),
                in.content());
        Instant now = clock.instant();
        DepositProof proof = new DepositProof(UUID.randomUUID(), transfer.getId(), file.id(), in.collectionPointId(),
                in.declaredReference(), in.depositDate(), now, key, hash);
        proofs.saveAndFlush(proof);
        transfer.moveTo(to, null);
        transfers.saveAndFlush(transfer);
        log(transfer, TransferLogEntry.Type.PROOF_SUBMITTED, from, to, actor.userId(), null,
                TransferLogEntry.Visibility.CLIENT, now);
        events.publishEvent(new TransferEvents.DepositProofSubmitted(UUID.randomUUID(), transfer.getId(),
                transfer.getReference(), transfer.getSenderUserId(), proof.getId(), now));
        return new CreationResult<>(view(transfer, false), true);
    }

    private ProofInput validateProof(DepositProofCommand command) {
        if (command == null) {
            throw ApiException.validation("body", "La requête est vide.");
        }
        List<FieldIssue> issues = new ArrayList<>();
        if (command.version() == null) {
            issues.add(FieldIssue.required("version"));
        }
        if (command.depositDate() == null) {
            issues.add(FieldIssue.required("depositDate"));
        }
        if (command.content() == null || command.content().length == 0) {
            issues.add(FieldIssue.required("file"));
        }
        String reference = blankToNull(command.declaredReference() == null ? null : command.declaredReference().strip());
        if (reference != null && reference.length() > 100) {
            issues.add(FieldIssue.invalid("declaredReference", "100 caractères au plus."));
        }
        if (!issues.isEmpty()) {
            throw ApiException.validation(issues);
        }
        return new ProofInput(command.version(), command.depositDate(), reference, command.collectionPointId(),
                command.originalName(), command.content());
    }

    @Override
    @Transactional(readOnly = true)
    public List<DepositProofView> depositProofs(Actor actor, UUID transferId) {
        Transfer t = actor.isStaff() ? load(transferId) : loadOwned(actor, transferId);
        return proofViews(t);
    }

    @Override
    @Transactional(readOnly = true)
    public ReceiptView receipt(Actor actor, UUID transferId) {
        Transfer t = actor.isStaff() ? load(transferId) : loadOwned(actor, transferId);
        if (t.getStatus() != TransferStatus.PAID) {
            throw new ApiException(ErrorCode.RECEIPT_NOT_AVAILABLE);
        }
        String senderName = users.find(t.getSenderUserId()).map(UserSummary::displayName).orElse(null);
        Instant confirmedAt = journal.firstReached(t.getId(), TransferStatus.DEPOSIT_CONFIRMED);
        return new ReceiptView(t.getId(), t.getReference(), t.getOriginCountry(), t.getDestinationCountry(),
                t.getAmountXaf(), t.getFeeRateBp(), t.getFeeXaf(), t.getTotalXaf(), senderName,
                t.getBeneficiaryFullName(), t.getBeneficiaryPhone(), t.getPayoutMethod(), t.getCreatedAt(),
                confirmedAt, t.getPaidAt(), true, ReceiptView.NOTICE);
    }

    @Override
    @Transactional
    public TransferView cancelByClient(Actor actor, UUID transferId, Long version, String rawReason) {
        requireClient(actor);
        Transfer t = loadOwned(actor, transferId);
        Versions.check(version, t.getVersion());
        TransferStatus from = t.getStatus();
        TransferStatus to = TransferTransitions.next(from, TransferAction.CANCEL, actor.role());
        String reason = Reasons.optional(rawReason);
        Instant now = clock.instant();
        t.moveTo(to, reason);
        transfers.saveAndFlush(t);
        log(t, TransferLogEntry.Type.STATUS_CHANGED, from, to, actor.userId(), reason,
                TransferLogEntry.Visibility.CLIENT, now);
        events.publishEvent(new TransferEvents.TransferCancelled(UUID.randomUUID(), t.getId(), t.getReference(),
                t.getSenderUserId(), false, false, reason, now));
        return view(t, false);
    }

    // ---------------------------------------------------------------- opérateur

    @Override
    @Transactional(readOnly = true)
    public PageResponse<TransferSummaryView> search(TransferSearch search, Pageable pageable) {
        Specification<Transfer> spec = filters(search);
        String query = blankToNull(search == null ? null : search.query());
        if (query != null) {
            spec = spec.and(matching(query));
        }
        var page = transfers.findAll(spec, pageable);
        Map<UUID, UserSummary> senders = users.findAll(
                page.getContent().stream().map(Transfer::getSenderUserId).collect(Collectors.toSet()));
        return PageResponse.of(page, t -> summary(t, senders.get(t.getSenderUserId())));
    }

    /** Recherche libre : référence, ou nom, e-mail, téléphone du client (via le module identity). */
    public Specification<Transfer> matching(String query) {
        Set<UUID> senders = users.search(Role.CLIENT, query, PageRequest.of(0, MAX_QUERY_MATCHING_USERS)).items()
                .stream().map(UserSummary::id).collect(Collectors.toSet());
        String pattern = likePattern(query);
        return (root, q, cb) -> senders.isEmpty()
                ? cb.like(cb.lower(root.get("reference")), pattern, '\\')
                : cb.or(cb.like(cb.lower(root.get("reference")), pattern, '\\'),
                        root.get("senderUserId").in(senders));
    }

    @Override
    @Transactional(readOnly = true)
    public TransferView getForStaff(UUID transferId) {
        return view(load(transferId), true);
    }

    @Override
    @Transactional
    public TransferView confirmDeposit(Actor actor, UUID transferId, Long version) {
        Decision d = begin(actor, transferId, version, TransferAction.CONFIRM_DEPOSIT);
        DepositProof proof = pendingProof(d.transfer())
                .orElseThrow(() -> new ApiException(ErrorCode.INVALID_STATUS_TRANSITION));
        proof.accept(actor.userId(), d.now());
        d.transfer().moveTo(d.to(), null);
        finish(d, TransferLogEntry.Type.PROOF_ACCEPTED, null);
        events.publishEvent(new TransferEvents.DepositConfirmed(UUID.randomUUID(), d.transfer().getId(),
                d.transfer().getReference(), d.transfer().getSenderUserId(), d.now()));
        return view(d.transfer(), true);
    }

    @Override
    @Transactional
    public TransferView rejectDeposit(Actor actor, UUID transferId, Long version, String rawReason) {
        Decision d = begin(actor, transferId, version, TransferAction.REJECT_DEPOSIT);
        String reason = Reasons.required(rawReason);
        DepositProof proof = pendingProof(d.transfer())
                .orElseThrow(() -> new ApiException(ErrorCode.INVALID_STATUS_TRANSITION));
        proof.refuse(actor.userId(), reason, d.now());
        d.transfer().moveTo(d.to(), reason);
        finish(d, TransferLogEntry.Type.PROOF_REFUSED, reason);
        events.publishEvent(new TransferEvents.DepositProofRefused(UUID.randomUUID(), d.transfer().getId(),
                d.transfer().getReference(), d.transfer().getSenderUserId(), proof.getId(), reason, d.now()));
        return view(d.transfer(), true);
    }

    @Override
    @Transactional
    public TransferView startProcessing(Actor actor, UUID transferId, Long version) {
        Decision d = begin(actor, transferId, version, TransferAction.START_PROCESSING);
        d.transfer().moveTo(d.to(), null);
        finish(d, TransferLogEntry.Type.STATUS_CHANGED, null);
        events.publishEvent(new TransferEvents.TransferProcessing(UUID.randomUUID(), d.transfer().getId(),
                d.transfer().getReference(), d.transfer().getSenderUserId(), d.now()));
        return view(d.transfer(), true);
    }

    @Override
    @Transactional
    public TransferView markPaid(Actor actor, UUID transferId, Long version) {
        Decision d = begin(actor, transferId, version, TransferAction.MARK_PAID);
        d.transfer().moveTo(d.to(), null);
        d.transfer().markPaid(d.now());
        finish(d, TransferLogEntry.Type.STATUS_CHANGED, null);
        events.publishEvent(new TransferEvents.TransferPaid(UUID.randomUUID(), d.transfer().getId(),
                d.transfer().getReference(), d.transfer().getSenderUserId(), d.transfer().getAmountXaf(), d.now()));
        return view(d.transfer(), true);
    }

    @Override
    @Transactional
    public TransferView cancelByOperator(Actor actor, UUID transferId, Long version, String rawReason) {
        Decision d = begin(actor, transferId, version, TransferAction.CANCEL);
        boolean refund = close(d, TransferAction.CANCEL, Reasons.required(rawReason));
        events.publishEvent(new TransferEvents.TransferCancelled(UUID.randomUUID(), d.transfer().getId(),
                d.transfer().getReference(), d.transfer().getSenderUserId(), true, refund,
                d.transfer().getStatusReason(), d.now()));
        return view(d.transfer(), true);
    }

    @Override
    @Transactional
    public TransferView reject(Actor actor, UUID transferId, Long version, String rawReason) {
        Decision d = begin(actor, transferId, version, TransferAction.REJECT);
        boolean refund = close(d, TransferAction.REJECT, Reasons.required(rawReason));
        events.publishEvent(new TransferEvents.TransferRejected(UUID.randomUUID(), d.transfer().getId(),
                d.transfer().getReference(), d.transfer().getSenderUserId(), refund, d.transfer().getStatusReason(),
                d.now()));
        return view(d.transfer(), true);
    }

    /**
     * Annulation ou rejet par l'opérateur : statut final, remboursement à prévoir après confirmation des fonds, et
     * refus automatique du justificatif encore en attente, sans entrée de journal ni événement séparés (AC-17).
     */
    private boolean close(Decision d, TransferAction action, String reason) {
        boolean refund = TransferTransitions.refundRequired(d.from(), action);
        pendingProof(d.transfer()).ifPresent(p -> p.refuse(d.actor().userId(), reason, d.now()));
        d.transfer().moveTo(d.to(), reason);
        if (refund) {
            d.transfer().markRefundRequired();
        }
        finish(d, TransferLogEntry.Type.STATUS_CHANGED, reason);
        return refund;
    }

    private record Decision(Actor actor, Transfer transfer, TransferStatus from, TransferStatus to, Instant now) {
    }

    private Decision begin(Actor actor, UUID transferId, Long version, TransferAction action) {
        requireStaff(actor);
        Transfer t = load(transferId);
        Versions.check(version, t.getVersion());
        TransferStatus from = t.getStatus();
        TransferStatus to = TransferTransitions.next(from, action, actor.role());
        return new Decision(actor, t, from, to, clock.instant());
    }

    private void finish(Decision d, TransferLogEntry.Type type, String message) {
        transfers.saveAndFlush(d.transfer());
        log(d.transfer(), type, d.from(), d.to(), d.actor().userId(), message, TransferLogEntry.Visibility.CLIENT,
                d.now());
    }

    @Override
    @Transactional(readOnly = true)
    public List<CommentView> comments(UUID transferId) {
        Transfer t = load(transferId);
        List<TransferLogEntry> notes = journal.findByTransferIdAndTypeOrderByIdAsc(t.getId(),
                TransferLogEntry.Type.NOTE);
        Map<UUID, UserSummary> authors = users.findAll(
                notes.stream().map(TransferLogEntry::getActorUserId).filter(Objects::nonNull).collect(Collectors.toSet()));
        return notes.stream().map(n -> comment(n, authors.get(n.getActorUserId()))).toList();
    }

    @Override
    @Transactional
    public CommentView addComment(Actor actor, UUID transferId, String text) {
        requireStaff(actor);
        Transfer t = load(transferId);
        String cleaned = text == null ? null : text.strip();
        if (cleaned == null || cleaned.isEmpty()) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, ErrorCode.VALIDATION_ERROR.defaultDetail(),
                    List.of(FieldIssue.required("text")));
        }
        if (cleaned.length() > MAX_COMMENT_LENGTH) {
            throw ApiException.validation("text", MAX_COMMENT_LENGTH + " caractères au plus.");
        }
        TransferLogEntry note = log(t, TransferLogEntry.Type.NOTE, null, null, actor.userId(), cleaned,
                TransferLogEntry.Visibility.INTERNAL, clock.instant());
        return comment(note, users.find(actor.userId()).orElse(null));
    }

    // ---------------------------------------------------------------- lectures pour le back-office

    @Override
    @Transactional(readOnly = true)
    public Map<TransferStatus, Long> countByStatus() {
        Map<TransferStatus, Long> counts = new EnumMap<>(TransferStatus.class);
        for (TransferStatus s : TransferStatus.values()) {
            counts.put(s, 0L);
        }
        transfers.countGroupedByStatus().forEach(c -> counts.put(c.getStatus(), c.getTotal()));
        return counts;
    }

    @Override
    @Transactional(readOnly = true)
    public List<DepositQueueItem> oldestPendingDeposits(int limit) {
        List<DepositProof> pending = proofs.findByStatusOrderBySubmittedAtAsc(DepositProofStatus.SUBMITTED,
                PageRequest.of(0, Math.max(1, Math.min(limit, 100))));
        Map<UUID, Transfer> byId = transfers.findAllById(
                pending.stream().map(DepositProof::getTransferId).collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(Transfer::getId, Function.identity()));
        return pending.stream()
                .filter(p -> byId.containsKey(p.getTransferId()))
                .map(p -> {
                    Transfer t = byId.get(p.getTransferId());
                    return new DepositQueueItem(t.getId(), t.getReference(), t.getSenderUserId(), t.getTotalXaf(),
                            p.getId(), p.getSubmittedAt());
                })
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public long countPendingDeposits() {
        return proofs.countByStatus(DepositProofStatus.SUBMITTED);
    }

    // ---------------------------------------------------------------- vues

    private TransferView view(Transfer t, boolean staff) {
        List<TransferLogEntry> entries = staff
                ? journal.findByTransferIdOrderByIdAsc(t.getId())
                : journal.findByTransferIdAndVisibilityOrderByIdAsc(t.getId(), TransferLogEntry.Visibility.CLIENT);
        Set<UUID> ids = new LinkedHashSet<>();
        entries.stream().map(TransferLogEntry::getActorUserId).filter(Objects::nonNull).forEach(ids::add);
        ids.add(t.getSenderUserId());
        Map<UUID, UserSummary> people = staff ? users.findAll(ids) : Map.of();
        List<TransferView.TimelineEntry> timeline = entries.stream().map(e -> {
            UUID who = e.getActorUserId();
            boolean bySender = t.getSenderUserId().equals(who);
            if (!staff) {
                return new TransferView.TimelineEntry(e.getId(), e.getType().name(), e.getFromStatus(),
                        e.getToStatus(), e.getMessage(), bySender ? "YOU" : "IFRIK", null, null, null,
                        e.getCreatedAt());
            }
            UserSummary person = who == null ? null : people.get(who);
            String label = who == null ? "SYSTEM" : bySender ? "CLIENT"
                    : person != null && person.role().isAgency() ? "AGENCY" : "STAFF";
            return new TransferView.TimelineEntry(e.getId(), e.getType().name(), e.getFromStatus(), e.getToStatus(),
                    e.getMessage(), label, who, person == null ? null : person.displayName(),
                    e.getVisibility().name(), e.getCreatedAt());
        }).toList();
        TransferView.Sender sender = null;
        if (staff) {
            UserSummary s = people.get(t.getSenderUserId());
            String kycStatus = kyc.statusOf(t.getSenderUserId()).map(Enum::name).orElse("NOT_SUBMITTED");
            sender = s == null
                    ? new TransferView.Sender(t.getSenderUserId(), null, null, null, kycStatus)
                    : new TransferView.Sender(s.id(), s.displayName(), s.email(), s.phone(), kycStatus);
        }
        // Le code n'est montré qu'à l'expéditeur, une fois les fonds confirmés et jusqu'au retrait.
        boolean showPickupCode = !staff && t.awaitsPickup();
        return new TransferView(t.getId(), t.getReference(), t.getOriginCountry(), t.getDestinationCountry(),
                t.getAmountXaf(), t.getFeeRateBp(), t.getFeeXaf(), t.getTotalXaf(), true, t.getPurpose(),
                t.getCreatedByAgencyId() == null ? TransferView.Channel.ONLINE : TransferView.Channel.COUNTER,
                t.getReceivedXaf(), t.getStatus(), t.getStatusReason(), t.isRefundRequired(), t.isRefundRequired() ? TransferView.REFUND_NOTICE : null,
                new TransferView.Beneficiary(t.getBeneficiaryFullName(), t.getBeneficiaryPhone(),
                        t.getBeneficiaryCountry(), t.getPayoutMethod(), new LinkedHashMap<>(t.getPayoutDetails())),
                showPickupCode ? t.getPickupCode() : null, proofViews(t), timeline, t.getStatus() == TransferStatus.PAID, t.getPaidAt(), t.getCreatedAt(),
                t.getUpdatedAt(), t.getVersion(), sender,
                TransferTransitions.allowedActions(t.getStatus(), staff ? Role.OPERATOR : Role.CLIENT));
    }

    private List<DepositProofView> proofViews(Transfer t) {
        return proofs.findByTransferIdOrderBySubmittedAtAsc(t.getId()).stream().map(p -> {
            Optional<StoredFileRef> file = documents.find(p.getStoredFileId());
            String pointLabel = p.getCollectionPointId() == null ? null
                    : catalog.collectionPoint(p.getCollectionPointId()).map(CollectionPointView::label).orElse(null);
            return new DepositProofView(p.getId(), p.getStoredFileId(),
                    file.map(StoredFileRef::originalName).orElse(null),
                    file.map(StoredFileRef::contentType).orElse(null),
                    file.map(StoredFileRef::sizeBytes).orElse(0L), p.getCollectionPointId(), pointLabel,
                    p.getDeclaredReference(), p.getDepositDate(), p.getStatus(), p.getRefusalReason(),
                    p.getSubmittedAt(), p.getReviewedAt());
        }).toList();
    }

    private static TransferSummaryView summary(Transfer t, UserSummary sender) {
        return new TransferSummaryView(t.getId(), t.getReference(), t.getOriginCountry(), t.getDestinationCountry(),
                t.getAmountXaf(), t.getFeeXaf(), t.getTotalXaf(), t.getStatus(), t.isRefundRequired(),
                t.getBeneficiaryFullName(), sender == null ? null : sender.id(),
                sender == null ? null : sender.displayName(), t.getCreatedAt(), t.getUpdatedAt(), t.getVersion());
    }

    private static CommentView comment(TransferLogEntry note, UserSummary author) {
        return new CommentView(note.getId(), note.getActorUserId(), author == null ? null : author.displayName(),
                note.getMessage(), note.getCreatedAt());
    }

    // ---------------------------------------------------------------- outils

    /** Filtres communs aux deux listes : statuts, sens, période de création (dates de Douala). */
    private Specification<Transfer> filters(TransferSearch search) {
        TransferSearch s = search == null ? TransferSearch.none() : search;
        String origin = upper(s.originCountry());
        String destination = upper(s.destinationCountry());
        return (root, q, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (s.statuses() != null && !s.statuses().isEmpty()) {
                predicates.add(root.get("status").in(s.statuses()));
            }
            if (origin != null) {
                predicates.add(cb.equal(root.get("originCountry"), origin));
            }
            if (destination != null) {
                predicates.add(cb.equal(root.get("destinationCountry"), destination));
            }
            if (s.createdFrom() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), BusinessTime.startOfDay(s.createdFrom())));
            }
            if (s.createdTo() != null) {
                predicates.add(cb.lessThan(root.get("createdAt"), BusinessTime.startOfDay(s.createdTo().plusDays(1))));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private static String likePattern(String query) {
        String escaped = query.toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
        return "%" + escaped + "%";
    }

    private TransferLogEntry log(Transfer t, TransferLogEntry.Type type, TransferStatus from, TransferStatus to,
            UUID actorId, String message, TransferLogEntry.Visibility visibility, Instant when) {
        return journal.save(new TransferLogEntry(t.getId(), type, from, to, actorId, message, visibility, when));
    }

    private Optional<DepositProof> pendingProof(Transfer t) {
        return proofs.findByTransferIdAndStatus(t.getId(), DepositProofStatus.SUBMITTED);
    }

    private Transfer load(UUID id) {
        return transfers.findById(id).orElseThrow(() -> ApiException.notFound("Transfert introuvable."));
    }

    /** Un transfert d'un autre client répond 404, pour ne pas révéler son existence. */
    private Transfer loadOwned(Actor actor, UUID id) {
        return transfers.findByIdAndSenderUserId(id, actor.userId())
                .orElseThrow(() -> ApiException.notFound("Transfert introuvable."));
    }

    private void requireKycValidated(UUID clientUserId) {
        if (kyc.isExpired(clientUserId)) {
            throw new ApiException(ErrorCode.KYC_EXPIRED);
        }
        if (!kyc.isValidated(clientUserId)) {
            throw new ApiException(ErrorCode.KYC_NOT_VALIDATED);
        }
    }

    private static void requireClient(Actor actor) {
        if (!actor.isClient()) {
            throw new ApiException(ErrorCode.ACCESS_DENIED);
        }
    }

    private static void requireStaff(Actor actor) {
        if (!actor.isStaff()) {
            throw new ApiException(ErrorCode.ACCESS_DENIED);
        }
    }

    private static String idempotencyKey(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String key = raw.strip();
        if (!IDEMPOTENCY_KEY.matcher(key).matches()) {
            throw ApiException.validation("Idempotency-Key", "1 à 64 caractères ASCII visibles, sans espace.");
        }
        return key;
    }

    private <T> T inReadTx(java.util.function.Supplier<T> work) {
        return readTx.execute(status -> work.get());
    }

    private static String country(String value, String field, List<FieldIssue> issues) {
        String s = upper(value);
        if (s == null) {
            issues.add(FieldIssue.required(field));
        } else if (!s.matches("^[A-Z]{2}$")) {
            issues.add(FieldIssue.invalid(field, "Code pays ISO à deux lettres attendu (ex. TD, CM)."));
        }
        return s;
    }

    private static String upper(String value) {
        return blankToNull(value == null ? null : value.strip().toUpperCase(Locale.ROOT));
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }
}
