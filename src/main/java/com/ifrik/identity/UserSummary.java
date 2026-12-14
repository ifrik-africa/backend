package com.ifrik.identity;

import com.ifrik.shared.Role;
import java.time.Instant;
import java.util.UUID;

/** Vue publique d'un compte (jamais le hash du mot de passe). */
public record UserSummary(UUID id, String email, String phone, String displayName, Role role, boolean enabled,
        Instant createdAt, Long version) {
}
