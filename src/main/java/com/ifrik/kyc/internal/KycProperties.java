package com.ifrik.kyc.internal;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Consentements requis à la soumission, dans leur version de texte courante (contenu à définir, CDC §6.1). */
@ConfigurationProperties("ifrik.kyc")
record KycProperties(@DefaultValue List<RequiredConsent> requiredConsents) {

    record RequiredConsent(String code, String version) {
    }
}
