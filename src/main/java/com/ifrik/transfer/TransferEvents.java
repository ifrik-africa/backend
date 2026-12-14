package com.ifrik.transfer;

import java.time.Instant;
import java.util.UUID;

/**
 * Événements publiés par le module transfer. {@code eventId} est généré à la publication et conservé par le registre
 * d'événements : une relivraison porte le même identifiant, ce qui rend les notifications idempotentes.
 */
public final class TransferEvents {

    private TransferEvents() {
    }

    public record TransferCreated(UUID eventId, UUID transferId, String reference, UUID senderUserId, long amountXaf,
            Instant occurredAt) {
    }

    public record DepositProofSubmitted(UUID eventId, UUID transferId, String reference, UUID senderUserId,
            UUID depositProofId, Instant occurredAt) {
    }

    public record DepositProofRefused(UUID eventId, UUID transferId, String reference, UUID senderUserId,
            UUID depositProofId, String reason, Instant occurredAt) {
    }

    public record DepositConfirmed(UUID eventId, UUID transferId, String reference, UUID senderUserId,
            Instant occurredAt) {
    }

    public record TransferProcessing(UUID eventId, UUID transferId, String reference, UUID senderUserId,
            Instant occurredAt) {
    }

    public record TransferPaid(UUID eventId, UUID transferId, String reference, UUID senderUserId, long amountXaf,
            Instant occurredAt) {
    }

    /** {@code byOperator} faux : annulation par le client lui même (pas de notification). */
    public record TransferCancelled(UUID eventId, UUID transferId, String reference, UUID senderUserId,
            boolean byOperator, boolean refundRequired, String reason, Instant occurredAt) {
    }

    public record TransferRejected(UUID eventId, UUID transferId, String reference, UUID senderUserId,
            boolean refundRequired, String reason, Instant occurredAt) {
    }
}
