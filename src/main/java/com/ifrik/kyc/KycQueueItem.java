package com.ifrik.kyc;

import java.time.Instant;
import java.util.UUID;

/** Élément de la file « KYC à traiter ». */
public record KycQueueItem(UUID kycFileId, UUID userId, String lastName, String firstNames, Instant submittedAt) {
}
