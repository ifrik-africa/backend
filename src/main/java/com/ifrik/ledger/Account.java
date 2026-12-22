package com.ifrik.ledger;

import java.util.UUID;

/** Désigne un compte UV. {@code ownerId} : agence ou client ; vide pour les comptes d'IFRIK. */
public record Account(Kind kind, UUID ownerId) {

    public enum Kind {
        /** Émetteur d'IFRIK : son solde négatif est la contrepartie des UV émis. */
        ISSUER,
        /** Frais encaissés par IFRIK, moins les commissions versées. */
        FEES,
        /** Taxe collectée pour l'État. */
        TAX,
        /** UV d'un super partenaire ou d'un agent. */
        FLOAT,
        /** Commissions gagnées par une agence, à convertir en UV. */
        COMMISSION,
        /** Portefeuille d'un client. */
        WALLET
    }

    public static final Account ISSUER = new Account(Kind.ISSUER, null);
    public static final Account FEES = new Account(Kind.FEES, null);
    public static final Account TAX = new Account(Kind.TAX, null);

    public static Account floatOf(UUID agencyId) {
        return new Account(Kind.FLOAT, agencyId);
    }

    public static Account commissionOf(UUID agencyId) {
        return new Account(Kind.COMMISSION, agencyId);
    }

    public static Account walletOf(UUID userId) {
        return new Account(Kind.WALLET, userId);
    }
}
