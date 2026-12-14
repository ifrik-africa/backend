package com.ifrik.transfer.internal;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import com.ifrik.shared.persistence.BaseEntity;
import com.ifrik.transfer.DepositProofStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Justificatif de dépôt. Tous les justificatifs successifs d'un transfert sont conservés. */
@Entity
@Table(name = "deposit_proof")
class DepositProof extends BaseEntity {

    @Column(name = "transfer_id", nullable = false, updatable = false)
    private UUID transferId;

    @Column(name = "stored_file_id", nullable = false, updatable = false)
    private UUID storedFileId;

    @Column(name = "collection_point_id", updatable = false)
    private UUID collectionPointId;

    @Column(name = "declared_reference", updatable = false, length = 100)
    private String declaredReference;

    @Column(name = "deposit_date", nullable = false, updatable = false)
    private LocalDate depositDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private DepositProofStatus status;

    @Column(name = "refusal_reason")
    private String refusalReason;

    @Column(name = "reviewed_by")
    private UUID reviewedBy;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "submitted_at", nullable = false, updatable = false)
    private Instant submittedAt;

    @Column(name = "idempotency_key", updatable = false, length = 64)
    private String idempotencyKey;

    @JdbcTypeCode(SqlTypes.CHAR)

    @Column(name = "idempotency_request_hash", updatable = false, length = 64)
    private String idempotencyRequestHash;

    protected DepositProof() {
    }

    DepositProof(UUID id, UUID transferId, UUID storedFileId, UUID collectionPointId, String declaredReference,
            LocalDate depositDate, Instant submittedAt, String idempotencyKey, String requestHash) {
        super(id);
        this.transferId = transferId;
        this.storedFileId = storedFileId;
        this.collectionPointId = collectionPointId;
        this.declaredReference = declaredReference;
        this.depositDate = depositDate;
        this.submittedAt = submittedAt;
        this.idempotencyKey = idempotencyKey;
        this.idempotencyRequestHash = requestHash;
        this.status = DepositProofStatus.SUBMITTED;
    }

    void accept(UUID reviewer, Instant when) {
        this.status = DepositProofStatus.ACCEPTED;
        this.reviewedBy = reviewer;
        this.reviewedAt = when;
    }

    void refuse(UUID reviewer, String reason, Instant when) {
        this.status = DepositProofStatus.REFUSED;
        this.refusalReason = reason;
        this.reviewedBy = reviewer;
        this.reviewedAt = when;
    }

    UUID getTransferId() {
        return transferId;
    }

    UUID getStoredFileId() {
        return storedFileId;
    }

    UUID getCollectionPointId() {
        return collectionPointId;
    }

    String getDeclaredReference() {
        return declaredReference;
    }

    LocalDate getDepositDate() {
        return depositDate;
    }

    DepositProofStatus getStatus() {
        return status;
    }

    String getRefusalReason() {
        return refusalReason;
    }

    Instant getReviewedAt() {
        return reviewedAt;
    }

    Instant getSubmittedAt() {
        return submittedAt;
    }

    String getIdempotencyRequestHash() {
        return idempotencyRequestHash;
    }
}
