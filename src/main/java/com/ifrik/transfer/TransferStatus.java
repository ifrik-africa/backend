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

    /** Libellé au guichet, imprimé sur la demande : l'agent et le client lisent où en est l'argent. */
    public String counterLabel() {
        return switch (this) {
            case PENDING_DEPOSIT -> "Demande émise, non encaissée";
            case PROOF_SUBMITTED -> "Justificatif de dépôt à vérifier";
            case DEPOSIT_TO_COMPLETE -> "Dépôt à compléter";
            case DEPOSIT_CONFIRMED -> "Encaissée, décaissement en attente d'autorisation";
            case PROCESSING -> "Décaissement autorisé";
            case PAID -> "Payée";
            case CANCELLED -> "Annulée";
            case REJECTED -> "Rejetée";
        };
    }

    public boolean isFinal() {
        return this == PAID || this == CANCELLED || this == REJECTED;
    }
}
