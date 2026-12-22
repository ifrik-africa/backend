package com.ifrik.identity.internal;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Accès à Keycloak. {@code publicUrl} est l'adresse vue par le navigateur (elle figure dans les jetons) ;
 * {@code internalUrl} est celle que l'API utilise, différente sous Docker Compose.
 */
@Validated
@ConfigurationProperties("ifrik.identity")
record IdentityProperties(
        @NotBlank String publicUrl,
        @NotBlank String internalUrl,
        @DefaultValue("ifrik") String realm,
        @DefaultValue("ifrik-api") String audience,
        @DefaultValue("ifrik-api") String clientId,
        @NotBlank(message = "IFRIK_KEYCLOAK_CLIENT_SECRET est obligatoire.") String clientSecret) {

    String issuer() {
        return publicUrl + "/realms/" + realm;
    }

    String jwkSetUri() {
        return internalUrl + "/realms/" + realm + "/protocol/openid-connect/certs";
    }

    String tokenUri() {
        return internalUrl + "/realms/" + realm + "/protocol/openid-connect/token";
    }

    String usersUri() {
        return internalUrl + "/admin/realms/" + realm + "/users";
    }
}
