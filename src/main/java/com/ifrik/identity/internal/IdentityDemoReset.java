package com.ifrik.identity.internal;

import com.ifrik.shared.DemoResettable;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Remise à zéro de la démo : supprime les comptes de la base et de Keycloak (appelé en dernier). Keycloak ne suit pas
 * la transaction : s'il tombe au milieu, relancer la démo sur une base et un Keycloak vides.
 */
@Component
@Profile("demo")
class IdentityDemoReset implements DemoResettable {

    private final JdbcTemplate jdbc;
    private final IdentityProvider provider;

    IdentityDemoReset(JdbcTemplate jdbc, IdentityProvider provider) {
        this.jdbc = jdbc;
        this.provider = provider;
    }

    @Override
    public int demoResetOrder() {
        return 60;
    }

    @Override
    public void resetForDemo() {
        jdbc.queryForList("select id from app_user", UUID.class).forEach(provider::delete);
        // DELETE et non TRUNCATE CASCADE, qui viderait aussi le compte UV émetteur d'IFRIK.
        jdbc.execute("delete from app_user");
    }
}
