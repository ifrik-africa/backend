package com.ifrik.kyc;

import java.time.Instant;
import java.util.UUID;

/** Ligne de la liste des dossiers du back-office. */
public record KycSummaryView(UUID id, UUID userId, KycStatus status, String lastName, String firstNames, String phone,
        String email, String residenceCountry, Instant submittedAt, Instant createdAt, Instant updatedAt, Long version) {
}
