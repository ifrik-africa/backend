package com.ifrik.wallet;

import java.time.Instant;
import java.util.UUID;

/** Retrait proposé par un agent. L'agent ne remet les espèces ({@code amountXaf}) qu'au statut CONFIRMED. */
public record WithdrawalView(UUID id, String clientName, String clientPhone, String agentCode, String agentName,
        long amountXaf, long feeXaf, long taxXaf, long totalXaf, WithdrawalStatus status, Instant expiresAt,
        Instant decidedAt, Instant createdAt, Long version) {
}
