package com.ifrik.kyc;

import java.time.Instant;
import java.util.UUID;

/** Événements publiés par le module kyc. {@code eventId} rend leur traitement idempotent. */
public final class KycEvents {

    private KycEvents() {
    }

    public record KycSubmitted(UUID eventId, UUID kycFileId, UUID userId, Instant occurredAt) {
    }

    public record KycValidated(UUID eventId, UUID kycFileId, UUID userId, Instant occurredAt) {
    }

    public record KycComplementRequested(UUID eventId, UUID kycFileId, UUID userId, String reason, Instant occurredAt) {
    }

    public record KycRejected(UUID eventId, UUID kycFileId, UUID userId, String reason, Instant occurredAt) {
    }
}
