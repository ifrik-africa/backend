package com.ifrik.transfer.internal;

import com.ifrik.transfer.TransferStatus;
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

/**
 * Journal unique du transfert (table transfer_event) : chronologie client, journal d'actions et notes internes,
 * filtrés par visibilité. Append only, trié par sa clé auto incrémentée.
 */
@Entity
@Table(name = "transfer_event")
class TransferLogEntry {

    enum Type {
        CREATED,
        STATUS_CHANGED,
        PROOF_SUBMITTED,
        PROOF_ACCEPTED,
        PROOF_REFUSED,
        NOTE,
        FORM_PRINTED
    }

    enum Visibility {
        CLIENT,
        INTERNAL
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "transfer_id", nullable = false, updatable = false)
    private UUID transferId;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, updatable = false, length = 20)
    private Type type;

    @Enumerated(EnumType.STRING)
    @Column(name = "from_status", updatable = false, length = 30)
    private TransferStatus fromStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "to_status", updatable = false, length = 30)
    private TransferStatus toStatus;

    @Column(name = "actor_user_id", updatable = false)
    private UUID actorUserId;

    @Column(name = "message", updatable = false)
    private String message;

    @Enumerated(EnumType.STRING)
    @Column(name = "visibility", nullable = false, updatable = false, length = 10)
    private Visibility visibility;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected TransferLogEntry() {
    }

    TransferLogEntry(UUID transferId, Type type, TransferStatus fromStatus, TransferStatus toStatus, UUID actorUserId,
            String message, Visibility visibility, Instant createdAt) {
        this.transferId = transferId;
        this.type = type;
        this.fromStatus = fromStatus;
        this.toStatus = toStatus;
        this.actorUserId = actorUserId;
        this.message = message;
        this.visibility = visibility;
        this.createdAt = createdAt;
    }

    Long getId() {
        return id;
    }

    UUID getTransferId() {
        return transferId;
    }

    Type getType() {
        return type;
    }

    TransferStatus getFromStatus() {
        return fromStatus;
    }

    TransferStatus getToStatus() {
        return toStatus;
    }

    UUID getActorUserId() {
        return actorUserId;
    }

    String getMessage() {
        return message;
    }

    Visibility getVisibility() {
        return visibility;
    }

    Instant getCreatedAt() {
        return createdAt;
    }
}
