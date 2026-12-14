package com.ifrik.collection;

/**
 * Frais indicatifs : montant × taux en points de base, arrondi au franc le plus proche, en arithmétique entière
 * (ADR 0002) : {@code fee = (amount × bp + 5 000) / 10 000}.
 */
public final class Fees {

    private Fees() {
    }

    public static long fee(long amountXaf, int feeRateBp) {
        return Math.addExact(Math.multiplyExact(amountXaf, (long) feeRateBp), 5_000L) / 10_000L;
    }
}
