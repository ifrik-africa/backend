package com.ifrik.transfer;

import com.ifrik.collection.PayoutMethod;
import java.util.Map;

/**
 * Demande de création. {@code expectedTotalXaf} est le total vu dans le devis : s'il ne correspond plus au calcul du
 * moment, la création est refusée (QUOTE_CHANGED).
 */
public record NewTransfer(String originCountry, String destinationCountry, Long amountXaf, Long expectedTotalXaf,
        Beneficiary beneficiary) {

    public record Beneficiary(String fullName, String phone, String country, PayoutMethod payoutMethod,
            Map<String, Object> payoutDetails) {
    }
}
