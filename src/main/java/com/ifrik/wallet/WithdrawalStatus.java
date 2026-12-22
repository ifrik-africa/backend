package com.ifrik.wallet;

public enum WithdrawalStatus {
    PENDING,
    CONFIRMED,
    REFUSED,
    /** Non confirmé à temps ; calculé à la lecture, jamais enregistré. */
    EXPIRED
}
