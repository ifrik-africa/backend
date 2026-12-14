package com.ifrik.transfer.internal;

import com.ifrik.shared.DemoResettable;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(TransferProperties.class)
class TransferConfig {

    /** Remise à zéro de la démo : vide les tables du module et repart à la référence 0001. */
    @Bean
    @Profile("demo")
    DemoResettable transferDemoReset(JdbcTemplate jdbc) {
        return new DemoResettable() {
            @Override
            public int demoResetOrder() {
                return 20;
            }

            @Override
            public void resetForDemo() {
                jdbc.execute("truncate table transfer_event, deposit_proof, transfer cascade");
                jdbc.execute("alter sequence transfer_reference_seq restart with 1");
            }
        };
    }
}
