package com.ifrik.ledger;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** Nouvelles valeurs d'un barème ; elles s'appliquent aux opérations suivantes. */
public record TariffUpdate(@NotNull @Min(1) Long minAmountXaf, @NotNull @Min(1) Long maxAmountXaf,
        @NotNull @Min(0) @Max(10_000) Integer feeRateBp, @NotNull @Min(0) Long feeMinXaf,
        @NotNull @Min(0) Long feeMaxXaf, @NotNull @Min(0) @Max(10_000) Integer taxRateBp,
        @NotNull @Min(0) Long taxFlatXaf, @NotNull @Min(0) @Max(10_000) Integer agentCommissionBp,
        @NotNull @Min(0) @Max(10_000) Integer superPartnerCommissionBp, @NotNull Long version) {
}
