package com.ifrik.identity.internal;

import jakarta.validation.constraints.NotBlank;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Réglages des jetons. Les clés RSA arrivent par IFRIK_JWT_PRIVATE_KEY et IFRIK_JWT_PUBLIC_KEY
 * (PEM, ou base64 sur une ligne) et ne sont jamais dans le dépôt.
 */
@Validated
@ConfigurationProperties("ifrik.jwt")
record JwtProperties(
        @NotBlank String issuer,
        @NotBlank String audience,
        @NotBlank String keyId,
        @NotBlank(message = "IFRIK_JWT_PRIVATE_KEY est obligatoire (voir scripts/GenerateJwtKeys.java)") String privateKey,
        @NotBlank(message = "IFRIK_JWT_PUBLIC_KEY est obligatoire (voir scripts/GenerateJwtKeys.java)") String publicKey,
        @DefaultValue("15m") Duration accessTokenTtl,
        @DefaultValue("7d") Duration refreshTokenTtl,
        @DefaultValue("30s") Duration refreshGracePeriod) {
}
