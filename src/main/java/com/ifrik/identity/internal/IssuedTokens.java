package com.ifrik.identity.internal;

import com.ifrik.shared.Role;
import java.time.Instant;
import java.util.UUID;

/** Paire de jetons remise au client après une connexion ou un rafraîchissement. */
record IssuedTokens(String accessToken, Instant accessExpiresAt, String refreshToken, Instant refreshExpiresAt,
        UUID userId, String displayName, Role role) {
}
