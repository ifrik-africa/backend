package com.ifrik.identity.internal;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("ifrik.security")
record SecurityProperties(@DefaultValue Cors cors, @DefaultValue LoginThrottle loginThrottle) {

    /** Origines du front autorisées (IFRIK_CORS_ALLOWED_ORIGINS, séparées par des virgules). */
    record Cors(@DefaultValue("http://localhost:5173") List<String> allowedOrigins) {
    }

    /**
     * Limitation des tentatives de connexion : après les essais gratuits, un délai qui double à chaque échec,
     * plafonné. Jamais de verrouillage de compte (ADR 0001).
     */
    record LoginThrottle(
            @DefaultValue("3") int freeAttemptsPerAccount,
            @DefaultValue("10") int freeAttemptsPerIp,
            @DefaultValue("1s") Duration baseDelay,
            @DefaultValue("5m") Duration maxDelay,
            @DefaultValue("15m") Duration forgetAfter) {
    }
}
