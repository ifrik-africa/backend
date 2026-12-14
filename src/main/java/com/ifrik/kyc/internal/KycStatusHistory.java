package com.ifrik.kyc.internal;

import com.ifrik.kyc.KycStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** Journal append only du dossier : une ligne par action, triée par sa clé auto incrémentée. */
@Entity
@Table(name = "kyc_status_history")
class KycStatusHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "kyc_file_id", nullable = false, updatable = false)
    private UUID kycFileId;

    @Enumerated(EnumType.STRING)
    @Column(name = "from_status", length = 30, updatable = false)
    private KycStatus fromStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "to_status", nullable = false, length = 30, updatable = false)
    private KycStatus toStatus;

    @Column(name = "actor_user_id", updatable = false)
    private UUID actorUserId;

    @Column(name = "reason", updatable = false)
    private String reason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected KycStatusHistory() {
    }

    KycStatusHistory(UUID kycFileId, KycStatus fromStatus, KycStatus toStatus, UUID actorUserId, String reason,
            Instant createdAt) {
        this.kycFileId = kycFileId;
        this.fromStatus = fromStatus;
        this.toStatus = toStatus;
        this.actorUserId = actorUserId;
        this.reason = reason;
        this.createdAt = createdAt;
    }

    Long getId() {
        return id;
    }

    KycStatus getFromStatus() {
        return fromStatus;
    }

    KycStatus getToStatus() {
        return toStatus;
    }

    UUID getActorUserId() {
        return actorUserId;
    }

    String getReason() {
        return reason;
    }

    Instant getCreatedAt() {
        return createdAt;
    }
}
