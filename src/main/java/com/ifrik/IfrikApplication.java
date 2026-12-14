package com.ifrik;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Point d'entrée de l'API IFRIK.
 *
 * <p>Monolithe modulaire (Spring Modulith) : chaque sous-package direct de {@code com.ifrik} est un module
 * métier qui n'expose que les types de son package racine. Voir docs/adr/0001 et 0002.
 */
@SpringBootApplication
@EnableScheduling
@EnableAsync
public class IfrikApplication {

    public static void main(String[] args) {
        SpringApplication.run(IfrikApplication.class, args);
    }
}
