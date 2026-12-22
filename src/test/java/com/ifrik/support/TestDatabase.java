package com.ifrik.support;

import com.ifrik.identity.internal.TestIdentityProvider;
import java.time.Duration;
import org.awaitility.Awaitility;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Remet la base dans l'état d'après les migrations (données de référence par défaut, aucune donnée métier). */
@Component
public class TestDatabase {

    private final JdbcTemplate jdbc;
    private final TestIdentityProvider provider;

    TestDatabase(JdbcTemplate jdbc, TestIdentityProvider provider) {
        this.jdbc = jdbc;
        this.provider = provider;
    }

    public void clean() {
        awaitEventsProcessed();
        provider.clear();
        jdbc.execute("""
                truncate table wallet_withdrawal, merchant, wallet, uv_operation, uv_request, agency, notification, transfer_event, deposit_proof, transfer, kyc_status_history, kyc_consent,
                    kyc_document, kyc_file, stored_file, collection_point, payout_point, app_user,
                    event_publication cascade""");
        jdbc.update("delete from uv_account where owner_id is not null");
        jdbc.update("update uv_account set balance_xaf = 0");
        jdbc.execute("alter sequence merchant_code_seq restart with 100001");
        jdbc.execute("alter sequence agency_code_seq restart with 1");
        jdbc.execute("alter sequence transfer_reference_seq restart with 1");
        jdbc.update("update country set active = true");
        jdbc.update("update corridor set fee_rate_bp = 150, active = true");
        jdbc.update("update payout_option set availability = 'AVAILABLE', config = case "
                + "when method = 'MOBILE_MONEY' then '{\"operators\": []}'::jsonb else '{}'::jsonb end");
    }

    /** Attend que les écouteurs asynchrones aient fini, pour ne pas vider la base sous leurs pieds. */
    public void awaitEventsProcessed() {
        Awaitility.await().atMost(Duration.ofSeconds(15)).pollInterval(Duration.ofMillis(100))
                .until(() -> count("select count(*) from event_publication where completion_date is null") == 0);
    }

    public long count(String sql, Object... args) {
        Long value = jdbc.queryForObject(sql, Long.class, args);
        return value == null ? 0 : value;
    }

    public JdbcTemplate jdbc() {
        return jdbc;
    }
}
