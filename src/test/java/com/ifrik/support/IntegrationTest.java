package com.ifrik.support;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Base des tests d'intégration : vraie base PostgreSQL migrée par Flyway, API appelée par MockMvc avec de vrais jetons.
 *
 * Par défaut la base vient de Testcontainers (postgres:19-alpine, Docker requis). Si la variable IFRIK_TEST_DB_URL
 * est définie (ainsi que IFRIK_TEST_DB_USER et IFRIK_TEST_DB_PASSWORD), cette base existante est utilisée à la place :
 * pratique sans Docker, ou en CI avec un service PostgreSQL. Elle est vidée avant chaque test.
 */
@SpringBootTest
@AutoConfigureMockMvc
public abstract class IntegrationTest {

    private static final String EXTERNAL_URL = System.getenv("IFRIK_TEST_DB_URL");
    private static final PostgreSQLContainer POSTGRES;
    private static final KeyPair JWT_KEYS;
    private static final Path STORAGE_DIR;

    static {
        if (EXTERNAL_URL == null || EXTERNAL_URL.isBlank()) {
            POSTGRES = new PostgreSQLContainer(DockerImageName.parse("postgres:19-alpine"));
            POSTGRES.start();
        } else {
            POSTGRES = null;
        }
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            JWT_KEYS = generator.generateKeyPair();
            STORAGE_DIR = Files.createTempDirectory("ifrik-test-files");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        if (POSTGRES != null) {
            registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
            registry.add("spring.datasource.username", POSTGRES::getUsername);
            registry.add("spring.datasource.password", POSTGRES::getPassword);
        } else {
            registry.add("spring.datasource.url", () -> EXTERNAL_URL);
            registry.add("spring.datasource.username", () -> env("IFRIK_TEST_DB_USER", "ifrik"));
            registry.add("spring.datasource.password", () -> env("IFRIK_TEST_DB_PASSWORD", ""));
        }
        Base64.Encoder b64 = Base64.getEncoder();
        registry.add("ifrik.jwt.private-key", () -> b64.encodeToString(JWT_KEYS.getPrivate().getEncoded()));
        registry.add("ifrik.jwt.public-key", () -> b64.encodeToString(JWT_KEYS.getPublic().getEncoded()));
        registry.add("ifrik.jwt.refresh-grace-period", () -> "0s");
        registry.add("ifrik.storage.dir", STORAGE_DIR::toString);
    }

    private static String env(String name, String fallback) {
        String value = System.getenv(name);
        return value == null ? fallback : value;
    }

    @Autowired
    protected Api api;

    @Autowired
    protected TestDatabase database;

    @BeforeEach
    void cleanDatabase() {
        database.clean();
    }
}
