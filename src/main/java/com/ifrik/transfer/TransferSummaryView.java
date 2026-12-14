package com.ifrik.transfer;

import java.time.Instant;
import java.util.UUID;

/** Ligne des listes de transferts. {@code senderName} n'est rempli que pour le back-office. */
public record TransferSummaryView(UUID id, String reference, String originCountry, String destinationCountry,
        long amountXaf, long feeXaf, long totalXaf, TransferStatus status, boolean refundRequired,
        String beneficiaryFullName, UUID senderUserId, String senderName, Instant createdAt, Instant updatedAt,
        Long version) {
}
