package com.ifrik.identity.internal;

import com.ifrik.shared.DemoResettable;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Remise à zéro de la démo : vide les comptes et les jetons (appelé en dernier, ADR 0002). */
@Component
@Profile("demo")
class IdentityDemoReset implements DemoResettable {

    private final JdbcTemplate jdbc;
    private final RefreshTokenService refreshTokens;
    private final LoginThrottle throttle;

    IdentityDemoReset(JdbcTemplate jdbc, RefreshTokenService refreshTokens, LoginThrottle throttle) {
        this.jdbc = jdbc;
        this.refreshTokens = refreshTokens;
        this.throttle = throttle;
    }

    @Override
    public int demoResetOrder() {
        return 60;
    }

    @Override
    public void resetForDemo() {
        jdbc.execute("truncate table refresh_token, app_user cascade");
        refreshTokens.clearMemory();
        throttle.clear();
    }
}
