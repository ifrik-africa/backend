package com.ifrik.ledger;

/** Nature d'une écriture du grand livre. */
public enum UvOperationType {
    /** IFRIK vers super partenaire, contre son versement. */
    ISSUE,
    /** Super partenaire vers agent. */
    SUPPLY,
    /** Retour d'UV au niveau supérieur. */
    RETURN,
    /** Transfert IFRIK : le client dépose des espèces chez l'agent. */
    CASH_IN,
    /** Transfert IFRIK : le bénéficiaire retire des espèces chez l'agent. */
    CASH_OUT,
    /** Dépôt d'espèces sur un portefeuille. */
    DEPOSIT,
    /** Retrait d'espèces d'un portefeuille. */
    WITHDRAWAL,
    /** Envoi d'un client à un autre. */
    P2P,
    MERCHANT_PAYMENT,
    /** Transfert IFRIK réglé depuis le portefeuille. */
    TRANSFER_PAYMENT,
    FEE,
    TAX,
    COMMISSION,
    /** L'agence convertit ses commissions en UV. */
    COMMISSION_PAYOUT
}
