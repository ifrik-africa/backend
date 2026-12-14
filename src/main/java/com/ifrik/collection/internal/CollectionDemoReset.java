package com.ifrik.collection.internal;

import com.ifrik.shared.DemoResettable;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Remise à zéro : les points de collecte et de retrait (données de démo) sont effacés ; les paramètres de
 * référence (taux, disponibilités) reviennent à leurs valeurs par défaut au lieu d'être vidés (ADR 0002).
 */
@Component
@Profile("demo")
class CollectionDemoReset implements DemoResettable {

    private final JdbcTemplate jdbc;

    CollectionDemoReset(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public int demoResetOrder() {
        return 50;
    }

    @Override
    public void resetForDemo() {
        jdbc.execute("truncate table collection_point, payout_point cascade");
        jdbc.update("update country set active = true");
        jdbc.update("update corridor set fee_rate_bp = ?, active = true, version = version + 1",
                Corridor.DEFAULT_FEE_RATE_BP);
        jdbc.update("update payout_option set availability = 'AVAILABLE', version = version + 1, config = case "
                + "when method = 'MOBILE_MONEY' then '{\"operators\": []}'::jsonb else '{}'::jsonb end");
    }
}
