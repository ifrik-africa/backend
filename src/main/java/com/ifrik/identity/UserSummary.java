package com.ifrik.identity;

import com.ifrik.shared.Role;
import java.time.Instant;
import java.util.UUID;

/** Vue publique d'un compte. {@code email} est vide pour un client créé au guichet, qui n'a pas de compte en ligne. */
public record UserSummary(UUID id, String email, String phone, String displayName, Role role, boolean enabled,
        Instant createdAt, Long version) {

    /** Faux pour un client créé au guichet : il ne peut pas se connecter (ADR 0006). */
    public boolean canSignIn() {
        return email != null;
    }
}
