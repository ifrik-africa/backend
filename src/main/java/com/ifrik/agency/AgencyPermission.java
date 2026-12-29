package com.ifrik.agency;

/**
 * Habilitations qu'IFRIK donne ou retire à une agence (ADR 0006). Aucune n'est donnée par défaut. Chacune est réservée
 * à un type d'agence : celui qui contrôle une identité au guichet n'approuve jamais le dossier.
 */
public enum AgencyPermission {
    /** Décider des dossiers KYC contrôlés par ses agents. */
    KYC_APPROVAL(AgencyType.SUPER_PARTNER),
    /** Encaisser les transferts IFRIK au guichet : un super partenaire ne sert pas de client. */
    CASH_COLLECTION(AgencyType.AGENT);

    private final AgencyType holder;

    AgencyPermission(AgencyType holder) {
        this.holder = holder;
    }

    public boolean isFor(AgencyType type) {
        return holder == type;
    }
}
