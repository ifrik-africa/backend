package com.ifrik.document;

import java.time.Instant;
import java.util.UUID;

/** Métadonnées d'un fichier stocké. Le contenu se télécharge par GET /api/v1/files/{id}. */
public record StoredFileRef(UUID id, UUID ownerUserId, FilePurpose purpose, String originalName, String contentType,
        long sizeBytes, String sha256, Instant createdAt) {
}
