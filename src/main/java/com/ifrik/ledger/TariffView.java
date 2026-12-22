package com.ifrik.ledger;

import java.util.UUID;

/** Barème d'une opération dans un pays. Taux en points de base (100 = 1 %) ; commissions en part du montant. */
public record TariffView(UUID id, String country, UvOperationType type, long minAmountXaf, long maxAmountXaf,
        int feeRateBp, long feeMinXaf, long feeMaxXaf, int taxRateBp, long taxFlatXaf, int agentCommissionBp,
        int superPartnerCommissionBp, Long version) {
}
