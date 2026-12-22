package com.ifrik.ledger;

import java.util.List;
import java.util.UUID;

/** Barème par pays et par opération. */
public interface Tariffs {

    /** Contrôle le montant et calcule frais et taxe. Montant hors limites : AMOUNT_OUT_OF_RANGE. */
    Charge charge(String country, UvOperationType type, Long amountXaf);

    /** Commissions, arrondies au franc inférieur. */
    Commissions commissions(String country, UvOperationType type, long amountXaf);

    record Commissions(long agentXaf, long superPartnerXaf) {
    }

    List<TariffView> all();

    TariffView update(UUID id, TariffUpdate update);
}
