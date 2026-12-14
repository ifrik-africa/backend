package com.ifrik.shared;

import java.util.Objects;
import java.util.UUID;

/** L'utilisateur qui fait l'action, tiré du jeton d'accès. Les services le reçoivent explicitement. */
public record Actor(UUID userId, Role role) {

    public Actor {
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(role, "role");
    }

    public boolean isClient() {
        return role == Role.CLIENT;
    }

    public boolean isStaff() {
        return role.isStaff();
    }
}
