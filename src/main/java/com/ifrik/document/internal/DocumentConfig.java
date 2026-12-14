package com.ifrik.document.internal;

import com.ifrik.shared.DemoResettable;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(StorageProperties.class)
class DocumentConfig {

    /** Remise à zéro de la démo : vide les métadonnées ; les fichiers sont effacés après validation. */
    @Bean
    @Profile("demo")
    DemoResettable documentDemoReset(JdbcTemplate jdbc) {
        return new DemoResettable() {
            @Override
            public int demoResetOrder() {
                return 40;
            }

            @Override
            public void resetForDemo() {
                jdbc.execute("truncate table stored_file cascade");
            }
        };
    }
}
