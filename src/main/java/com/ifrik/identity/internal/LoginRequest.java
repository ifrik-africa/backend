package com.ifrik.identity.internal;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Connexion : {@code login} est un e-mail (s'il contient « @ ») ou un téléphone au format international. */
record LoginRequest(@NotBlank @Size(max = 254) String login, @NotBlank @Size(max = 200) String password) {
}
