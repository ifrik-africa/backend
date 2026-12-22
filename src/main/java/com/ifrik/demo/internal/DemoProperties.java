package com.ifrik.demo.internal;

import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Mots de passe des comptes de démonstration, lus dans IFRIK_DEMO_*_PASSWORD, sans valeur par défaut : avec le profil
 * demo, l'API refuse de démarrer si l'un manque (ADR 0001).
 */
@Validated
@ConfigurationProperties("ifrik.demo")
record DemoProperties(
        @NotBlank(message = "IFRIK_DEMO_CLIENT_PASSWORD est obligatoire avec le profil demo.") String clientPassword,
        @NotBlank(message = "IFRIK_DEMO_OPERATOR_PASSWORD est obligatoire avec le profil demo.") String operatorPassword,
        @NotBlank(message = "IFRIK_DEMO_AGENT_PASSWORD est obligatoire avec le profil demo.") String agentPassword,
        @NotBlank(message = "IFRIK_DEMO_WALLET_PIN est obligatoire avec le profil demo.") String walletPin,
        @NotBlank(message = "IFRIK_DEMO_ADMIN_PASSWORD est obligatoire avec le profil demo.") String adminPassword,
        boolean resetEnabled) {
}
