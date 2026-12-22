package com.ifrik.identity.internal;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("ifrik.security")
record SecurityProperties(@DefaultValue Cors cors) {

    /** Origines du front autorisées (IFRIK_CORS_ALLOWED_ORIGINS, séparées par des virgules). */
    record Cors(@DefaultValue("http://localhost:5173") List<String> allowedOrigins) {
    }
}
