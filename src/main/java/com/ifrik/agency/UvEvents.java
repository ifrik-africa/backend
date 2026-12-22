package com.ifrik.agency;

import java.time.Instant;
import java.util.UUID;

/** Événements publiés par le module agency ; {@code eventId} rend les notifications idempotentes. */
public final class UvEvents {

    private UvEvents() {
    }

    /** {@code managerUserId} : responsable de l'agence qui a fait la demande. */
    public record UvRequestDecided(UUID eventId, UUID requestId, UUID managerUserId, long amountXaf, boolean approved,
            String reason, Instant occurredAt) {
    }

    /** UV reçus sans demande : {@code managerUserId} est le responsable de l'agence créditée. */
    public record UvReceived(UUID eventId, UUID managerUserId, long amountXaf, Instant occurredAt) {
    }

    /** Le solde d'une agence vient de passer sous son seuil : elle et son super partenaire sont prévenus. */
    public record UvBalanceLow(UUID eventId, UUID recipientUserId, String agencyCode, long balanceXaf,
            Instant occurredAt) {
    }
}
