package com.ifrik.agency;

import java.time.Instant;
import java.util.UUID;

/** Demande d'UV. {@code paymentReference} : versement fait en échange (bordereau, reçu…). */
public record UvRequestView(UUID id, UUID agencyId, String agencyCode, String agencyName, long amountXaf,
        String paymentReference, UvRequestStatus status, String reason, Instant decidedAt, Instant createdAt,
        Long version) {
}
