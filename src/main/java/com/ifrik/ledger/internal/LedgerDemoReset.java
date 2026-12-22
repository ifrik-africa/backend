package com.ifrik.ledger.internal;

import com.ifrik.shared.DemoResettable;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Vide le grand livre avant les transferts et les comptes. Le barème, réglé par l'admin, est conservé. */
@Component
@Profile("demo")
class LedgerDemoReset implements DemoResettable {

    private final JdbcTemplate jdbc;

    LedgerDemoReset(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public int demoResetOrder() {
        return 12;
    }

    @Override
    public void resetForDemo() {
        jdbc.execute("truncate table uv_operation");
        jdbc.execute("delete from uv_account where owner_id is not null");
        jdbc.execute("update uv_account set balance_xaf = 0");
    }
}
