package com.ifrik.notification.internal;

import com.ifrik.shared.DemoResettable;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration(proxyBeanMethods = false)
class NotificationConfig {

    @Bean
    @Profile("demo")
    DemoResettable notificationDemoReset(JdbcTemplate jdbc) {
        return new DemoResettable() {
            @Override
            public int demoResetOrder() {
                return 10;
            }

            @Override
            public void resetForDemo() {
                jdbc.execute("truncate table notification");
            }
        };
    }
}
