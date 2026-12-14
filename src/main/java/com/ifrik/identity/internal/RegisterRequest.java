package com.ifrik.identity.internal;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Inscription d'un client : nom, prénoms, téléphone international, e-mail, mot de passe. */
record RegisterRequest(
        @NotBlank @Size(max = 150) String firstNames,
        @NotBlank @Size(max = 100) String lastName,
        @NotBlank @Size(max = 25) String phone,
        @NotBlank @Email @Size(max = 254) String email,
        @NotBlank @Size(min = 8, max = 72) String password) {
}
