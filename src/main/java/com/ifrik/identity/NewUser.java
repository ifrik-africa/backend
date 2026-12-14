package com.ifrik.identity;

import com.ifrik.shared.Role;
import java.util.UUID;

/** Demande de création d'un compte (opérateur créé par un admin, ou comptes du jeu de démo). */
public record NewUser(String email, String phone, String displayName, String rawPassword, Role role, UUID createdBy) {
}
