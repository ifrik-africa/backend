package com.ifrik.transfer;

import com.ifrik.collection.PayoutMethod;
import java.time.Instant;
import java.util.UUID;

/** Reçu simulé, calculé à partir d'un transfert PAID et jamais stocké. */
public record ReceiptView(UUID transferId, String reference, String originCountry, String destinationCountry,
        long amountXaf, int feeRateBp, long feeXaf, long totalXaf, String senderName, String beneficiaryFullName,
        String beneficiaryPhone, PayoutMethod payoutMethod, Instant createdAt, Instant depositConfirmedAt,
        Instant paidAt, boolean fictitious, String notice) {

    public static final String NOTICE = "Reçu fictif : démonstration, aucun paiement réel n'a été effectué.";
}
