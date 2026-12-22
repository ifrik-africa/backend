package com.ifrik.wallet;

public enum PinStatus {
    SET,
    /** Trop d'erreurs : IFRIK doit réinitialiser le code. */
    BLOCKED,
    /** Réinitialisé : le client doit en choisir un nouveau. */
    TO_CHOOSE
}
