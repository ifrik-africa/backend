package com.ifrik.shared;

/** Rôles de l'API (ADR 0001, AC-1). */
public enum Role {
    CLIENT,
    OPERATOR,
    SUPER_PARTNER,
    AGENT,
    ADMIN;

    public String authority() {
        return "ROLE_" + name();
    }

    /** Opérateur ou admin : les deux voient tous les dossiers et peuvent faire les actions du back-office. */
    public boolean isStaff() {
        return this == OPERATOR || this == ADMIN;
    }

    /** Super partenaire ou agent : responsable d'une agence du réseau (ADR 0004). */
    public boolean isAgency() {
        return this == SUPER_PARTNER || this == AGENT;
    }
}
