package com.ifrik.ledger;

/** Frais et taxe d'une opération, à la charge du client, en plus du montant. */
public record Charge(long amountXaf, long feeXaf, long taxXaf) {

    public long totalXaf() {
        return amountXaf + feeXaf + taxXaf;
    }
}
