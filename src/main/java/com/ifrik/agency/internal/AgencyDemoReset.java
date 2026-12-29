package com.ifrik.agency.internal;

import com.ifrik.shared.DemoResettable;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Vide le réseau, après les portefeuilles, transferts et dossiers KYC qui le citent, et avant les comptes. */
@Component
@Profile("demo")
class AgencyDemoReset implements DemoResettable {

    private final JdbcTemplate jdbc;

    AgencyDemoReset(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public int demoResetOrder() {
        return 35;
    }

    @Override
    public void resetForDemo() {
        jdbc.execute("truncate table uv_request");
        jdbc.execute("delete from agency where super_partner_id is not null");
        jdbc.execute("delete from agency");
        jdbc.execute("alter sequence agency_code_seq restart with 1");
    }
}
