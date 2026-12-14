package com.ifrik.transfer;

import com.ifrik.collection.DepositInstructions;
import java.util.UUID;

/** Écran C06 : référence et montants du transfert, plus les points et comptes fictifs du pays d'origine. */
public record TransferDepositInstructions(UUID transferId, String reference, TransferStatus status, long amountXaf,
        long feeXaf, long totalXaf, boolean feesIndicative, DepositInstructions deposit) {
}
