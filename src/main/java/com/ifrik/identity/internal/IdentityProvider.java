package com.ifrik.identity.internal;

import java.util.UUID;

/**
 * Fournisseur d'identité externe (ADR 0003) : il garde les mots de passe, connecte les utilisateurs et émet les jetons.
 * L'API n'a besoin que de ces quelques actions. L'identifiant renvoyé à la création est le {@code sub} des jetons.
 */
interface IdentityProvider {

    record NewIdentity(String email, String phone, String displayName, String rawPassword) {
    }

    UUID create(NewIdentity identity);

    /** Une désactivation ferme aussi toutes les sessions de l'utilisateur. */
    void setEnabled(UUID id, boolean enabled);

    /** Sans effet si le compte n'existe pas. */
    void delete(UUID id);
}
