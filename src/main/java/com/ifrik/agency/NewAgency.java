package com.ifrik.agency;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Super partenaire ou agent à créer, avec le compte de son responsable. */
public record NewAgency(
        @NotBlank @Size(max = 150) String name,
        @NotBlank @Size(max = 100) String city,
        @Size(max = 200) String address,
        @NotNull @Valid Manager manager) {

    public record Manager(@NotBlank @Email @Size(max = 254) String email, @NotBlank @Size(max = 25) String phone,
            @NotBlank @Size(max = 120) String displayName, @NotBlank @Size(min = 8, max = 72) String password) {
    }
}
