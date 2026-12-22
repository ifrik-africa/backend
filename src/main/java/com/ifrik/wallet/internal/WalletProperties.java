package com.ifrik.wallet.internal;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/** Plafonds d'un portefeuille (à valider avec la conformité) et délai pour confirmer un retrait. */
@Validated
@ConfigurationProperties("ifrik.wallet")
record WalletProperties(
        @Positive @DefaultValue("2500000") long dailyLimitXaf,
        @Positive @DefaultValue("10000000") long monthlyLimitXaf,
        @Positive @DefaultValue("10000000") long maxBalanceXaf,
        @NotNull @DefaultValue("5m") Duration withdrawalTimeout) {
}
