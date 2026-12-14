package com.ifrik.identity.internal;

import java.time.Clock;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Purge quotidienne des jetons de rafraîchissement expirés depuis plus d'un jour (IDN-12). */
@Component
class IdentityMaintenance {

    private static final Logger log = LoggerFactory.getLogger(IdentityMaintenance.class);

    private final RefreshTokenService refreshTokens;
    private final Clock clock;

    IdentityMaintenance(RefreshTokenService refreshTokens, Clock clock) {
        this.refreshTokens = refreshTokens;
        this.clock = clock;
    }

    @Scheduled(cron = "${ifrik.jobs.refresh-token-purge-cron:0 15 3 * * *}", zone = "Africa/Douala")
    void purgeExpiredRefreshTokens() {
        int deleted = refreshTokens.purgeExpiredBefore(clock.instant().minus(Duration.ofDays(1)));
        if (deleted > 0) {
            log.info("{} jeton(s) de rafraîchissement expiré(s) supprimé(s)", deleted);
        }
    }
}
