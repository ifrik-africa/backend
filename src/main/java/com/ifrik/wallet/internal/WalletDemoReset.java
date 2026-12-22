package com.ifrik.wallet.internal;

import com.ifrik.shared.DemoResettable;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
@Profile("demo")
class WalletDemoReset implements DemoResettable {

    private final JdbcTemplate jdbc;

    WalletDemoReset(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public int demoResetOrder() {
        return 13;
    }

    @Override
    public void resetForDemo() {
        jdbc.execute("truncate table wallet_withdrawal, merchant, wallet");
        jdbc.execute("alter sequence merchant_code_seq restart with 100001");
    }
}
