package com.ifrik.transfer;

/** Statuts du transfert (ADR 0002, « Cycle du transfert »). Les libellés affichés sont gérés par le front. */
public enum TransferStatus {
    PENDING_DEPOSIT,
    PROOF_SUBMITTED,
    DEPOSIT_TO_COMPLETE,
    DEPOSIT_CONFIRMED,
    PROCESSING,
    PAID,
    CANCELLED,
    REJECTED;

    public boolean isFinal() {
        return this == PAID || this == CANCELLED || this == REJECTED;
    }
}
