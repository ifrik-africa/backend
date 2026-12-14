package com.ifrik.kyc.internal;

import com.ifrik.shared.DemoResettable;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(KycProperties.class)
class KycConfig {

    @Bean
    @Profile("demo")
    DemoResettable kycDemoReset(JdbcTemplate jdbc) {
        return new DemoResettable() {
            @Override
            public int demoResetOrder() {
                return 30;
            }

            @Override
            public void resetForDemo() {
                jdbc.execute("truncate table kyc_status_history, kyc_consent, kyc_document, kyc_file cascade");
            }
        };
    }
}
