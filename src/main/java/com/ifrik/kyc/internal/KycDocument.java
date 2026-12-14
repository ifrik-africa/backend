package com.ifrik.kyc.internal;

import com.ifrik.kyc.KycSide;
import com.ifrik.shared.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Pièce d'identité d'un dossier. Une pièce remplacée garde sa ligne (replaced_at) et reste visible des opérateurs. */
@Entity
@Table(name = "kyc_document")
class KycDocument extends BaseEntity {

    @Column(name = "kyc_file_id", nullable = false, updatable = false)
    private UUID kycFileId;

    @Enumerated(EnumType.STRING)
    @Column(name = "side", nullable = false, length = 5)
    private KycSide side;

    @Column(name = "stored_file_id", nullable = false, updatable = false)
    private UUID storedFileId;

    @Column(name = "uploaded_at", nullable = false)
    private Instant uploadedAt;

    @Column(name = "replaced_at")
    private Instant replacedAt;

    protected KycDocument() {
    }

    KycDocument(UUID kycFileId, KycSide side, UUID storedFileId, Instant uploadedAt) {
        super(UUID.randomUUID());
        this.kycFileId = kycFileId;
        this.side = side;
        this.storedFileId = storedFileId;
        this.uploadedAt = uploadedAt;
    }

    void markReplaced(Instant now) {
        this.replacedAt = now;
    }

    boolean isActive() {
        return replacedAt == null;
    }

    UUID getKycFileId() {
        return kycFileId;
    }

    KycSide getSide() {
        return side;
    }

    UUID getStoredFileId() {
        return storedFileId;
    }

    Instant getUploadedAt() {
        return uploadedAt;
    }

    Instant getReplacedAt() {
        return replacedAt;
    }
}
