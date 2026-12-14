package com.ifrik.identity.internal;

import com.ifrik.shared.Role;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;

/** Paire de jetons ; {@code expiresIn} et {@code refreshExpiresIn} sont en secondes. */
record AuthResponse(String accessToken, String tokenType, long expiresIn, String refreshToken, long refreshExpiresIn,
        AuthUser user) {

    record AuthUser(UUID id, String displayName, Role role) {
    }

    static AuthResponse from(IssuedTokens tokens, Clock clock) {
        long access = Math.max(0, Duration.between(clock.instant(), tokens.accessExpiresAt()).toSeconds());
        long refresh = Math.max(0, Duration.between(clock.instant(), tokens.refreshExpiresAt()).toSeconds());
        return new AuthResponse(tokens.accessToken(), "Bearer", access, tokens.refreshToken(), refresh,
                new AuthUser(tokens.userId(), tokens.displayName(), tokens.role()));
    }
}
