package com.ifrik.transfer;

import java.time.LocalDate;
import java.util.UUID;

/** Déclaration de dépôt : fichier du justificatif, date du dépôt, point de collecte et référence facultatifs. */
public record DepositProofCommand(Long version, LocalDate depositDate, String declaredReference,
        UUID collectionPointId, String originalName, byte[] content) {
}
