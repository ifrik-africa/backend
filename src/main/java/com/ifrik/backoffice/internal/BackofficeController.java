package com.ifrik.backoffice.internal;

import com.ifrik.identity.UserDirectory;
import com.ifrik.identity.UserSummary;
import com.ifrik.kyc.KycQueries;
import com.ifrik.kyc.KycQueueItem;
import com.ifrik.kyc.KycStatus;
import com.ifrik.shared.PageResponse;
import com.ifrik.shared.Pagination;
import com.ifrik.shared.Role;
import com.ifrik.transfer.DepositQueueItem;
import com.ifrik.transfer.TransferQueries;
import com.ifrik.transfer.TransferStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Écran B02 (tableau de bord) et B03 (liste des clients). */
@RestController
@RequestMapping("/api/v1/backoffice")
@Tag(name = "Back-office : tableau de bord")
class BackofficeController {

    private static final int QUEUE_PREVIEW = 10;

    private final KycQueries kyc;
    private final TransferQueries transfers;
    private final UserDirectory users;

    BackofficeController(KycQueries kyc, TransferQueries transfers, UserDirectory users) {
        this.kyc = kyc;
        this.transfers = transfers;
        this.users = users;
    }

    record Dashboard(Map<TransferStatus, Long> transfersByStatus, Map<KycStatus, Long> kycByStatus,
            Queue<KycQueueEntry> kycToReview, Queue<DepositQueueEntry> depositsToVerify) {
    }

    record Queue<T>(long count, List<T> oldest) {
    }

    record KycQueueEntry(UUID kycFileId, UUID userId, String clientName, Instant submittedAt) {
    }

    record DepositQueueEntry(UUID transferId, String reference, UUID senderUserId, String senderName, long totalXaf,
            UUID depositProofId, Instant proofSubmittedAt) {
    }

    record ClientRow(UUID id, String displayName, String email, String phone, boolean enabled, String kycStatus,
            Instant createdAt) {
    }

    @GetMapping("/dashboard")
    @Operation(summary = "Compteurs par statut et files « KYC à traiter » et « Dépôts à vérifier » (plus anciens d'abord)")
    Dashboard dashboard() {
        Map<KycStatus, Long> kycCounts = kyc.countByStatus();
        List<KycQueueItem> kycQueue = kyc.oldestSubmitted(QUEUE_PREVIEW);
        List<DepositQueueItem> depositQueue = transfers.oldestPendingDeposits(QUEUE_PREVIEW);
        Map<UUID, UserSummary> senders = users.findAll(
                depositQueue.stream().map(DepositQueueItem::senderUserId).collect(Collectors.toSet()));
        List<KycQueueEntry> kycEntries = kycQueue.stream()
                .map(k -> new KycQueueEntry(k.kycFileId(), k.userId(), fullName(k), k.submittedAt()))
                .toList();
        List<DepositQueueEntry> depositEntries = depositQueue.stream().map(d -> {
            UserSummary sender = senders.get(d.senderUserId());
            return new DepositQueueEntry(d.transferId(), d.reference(), d.senderUserId(),
                    sender == null ? null : sender.displayName(), d.totalXaf(), d.depositProofId(),
                    d.proofSubmittedAt());
        }).toList();
        return new Dashboard(transfers.countByStatus(), kycCounts,
                new Queue<>(kycCounts.getOrDefault(KycStatus.SUBMITTED, 0L), kycEntries),
                new Queue<>(transfers.countPendingDeposits(), depositEntries));
    }

    @GetMapping("/clients")
    @Operation(summary = "Clients avec leur statut KYC ; recherche par nom, e-mail ou téléphone")
    PageResponse<ClientRow> clients(@RequestParam(required = false) String q, Pageable pageable) {
        PageResponse<UserSummary> page = users.search(Role.CLIENT, q,
                Pagination.sanitize(pageable, Set.of("createdAt", "displayName", "email"),
                        Sort.by(Sort.Order.desc("createdAt"))));
        Map<UUID, KycStatus> statuses = kyc.statusesOf(page.items().stream().map(UserSummary::id).toList());
        return page.map(u -> new ClientRow(u.id(), u.displayName(), u.email(), u.phone(), u.enabled(),
                statuses.containsKey(u.id()) ? statuses.get(u.id()).name() : "NOT_SUBMITTED", u.createdAt()));
    }

    private static String fullName(KycQueueItem k) {
        String first = k.firstNames() == null ? "" : k.firstNames();
        String last = k.lastName() == null ? "" : k.lastName();
        String name = (first + " " + last).strip();
        return name.isEmpty() ? null : name;
    }
}
