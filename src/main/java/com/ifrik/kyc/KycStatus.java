package com.ifrik.kyc;

/** Cycle du dossier KYC (ADR 0002). « Non soumis » n'est pas stocké : c'est l'absence de dossier. */
public enum KycStatus {
    DRAFT,
    SUBMITTED,
    COMPLEMENT_REQUESTED,
    VALIDATED,
    REJECTED
}
