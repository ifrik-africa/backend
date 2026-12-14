package com.ifrik.notification;

/** Types de notification ; le front choisit le texte affiché à partir du type et des paramètres. */
public enum NotificationType {
    KYC_VALIDATED,
    KYC_COMPLEMENT_REQUESTED,
    KYC_REJECTED,
    DEPOSIT_PROOF_REFUSED,
    DEPOSIT_CONFIRMED,
    TRANSFER_PROCESSING,
    TRANSFER_PAID,
    TRANSFER_CANCELLED,
    TRANSFER_REJECTED
}
