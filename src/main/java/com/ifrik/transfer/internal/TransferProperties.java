package com.ifrik.transfer.internal;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * {@code maxAmount} : plafond technique d'un transfert en XAF (IFRIK_TRANSFER_MAX_AMOUNT).
 * {@code referencePrefix} : préfixe des références (IFK, ou IFK-DEMO avec le profil demo).
 */
@Validated
@ConfigurationProperties("ifrik.transfer")
record TransferProperties(
        @Positive(message = "ifrik.transfer.max-amount doit être un entier positif.") long maxAmount,
        @NotBlank @Pattern(regexp = "[A-Z0-9-]{1,10}",
                message = "ifrik.transfer.reference-prefix : 1 à 10 caractères parmi A-Z, 0-9 et tiret.")
        String referencePrefix) {
}
