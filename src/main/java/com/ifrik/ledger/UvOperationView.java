package com.ifrik.ledger;

import java.time.Instant;
import java.util.UUID;

/**
 * Ligne d'un relevé. {@code amountXaf} est positif pour une entrée, négatif pour une sortie. Les écritures d'une même
 * opération (montant, frais, taxe) partagent {@code operationId}.
 */
public record UvOperationView(long id, UUID operationId, UvOperationType type, long amountXaf, long balanceAfterXaf,
        String counterparty, String reference, Instant createdAt) {
}
