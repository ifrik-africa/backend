package com.ifrik.transfer;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Un justificatif et sa décision. Le fichier se télécharge par GET /api/v1/files/{fileId}. */
public record DepositProofView(UUID id, UUID fileId, String originalName, String contentType, long sizeBytes,
        UUID collectionPointId, String collectionPointLabel, String declaredReference, LocalDate depositDate,
        DepositProofStatus status, String refusalReason, Instant submittedAt, Instant reviewedAt) {
}
