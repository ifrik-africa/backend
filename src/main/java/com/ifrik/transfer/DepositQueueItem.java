package com.ifrik.transfer;

import java.time.Instant;
import java.util.UUID;

/** Élément de la file « Dépôts à vérifier ». */
public record DepositQueueItem(UUID transferId, String reference, UUID senderUserId, long totalXaf,
        UUID depositProofId, Instant proofSubmittedAt) {
}
