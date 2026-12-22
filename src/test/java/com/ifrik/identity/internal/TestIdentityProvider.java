package com.ifrik.identity.internal;

import com.ifrik.shared.ApiException;
import com.ifrik.shared.ErrorCode;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/**
 * Remplace Keycloak dans les tests : comptes en mémoire et vrais jetons signés, contrôlés avec les règles de l'API.
 * Les échanges avec Keycloak lui-même sont couverts par {@link KeycloakIdentityProviderTest}.
 */
public class TestIdentityProvider implements IdentityProvider {

    private record Account(UUID id, NewIdentity identity, boolean enabled) {
    }

    private final Map<UUID, Account> accounts = new ConcurrentHashMap<>();
    private final KeyPair keys;
    private final NimbusJwtEncoder encoder;
    private final IdentityProperties properties;

    TestIdentityProvider(IdentityProperties properties) throws Exception {
        this.properties = properties;
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        keys = generator.generateKeyPair();
        encoder = new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(
                new RSAKey.Builder((RSAPublicKey) keys.getPublic()).privateKey(keys.getPrivate()).build())));
    }

    @Override
    public UUID create(NewIdentity identity) {
        if (byLogin(identity.email()).isPresent() || byLogin(identity.phone()).isPresent()) {
            throw new ApiException(ErrorCode.CONFLICT);
        }
        UUID id = UUID.randomUUID();
        accounts.put(id, new Account(id, identity, true));
        return id;
    }

    @Override
    public void setEnabled(UUID id, boolean enabled) {
        accounts.computeIfPresent(id, (k, a) -> new Account(id, a.identity(), enabled));
    }

    @Override
    public void delete(UUID id) {
        accounts.remove(id);
    }

    /** Connexion comme chez Keycloak, par e-mail ou téléphone ; vide si elle est refusée. */
    public Optional<String> login(String login, String password) {
        return byLogin(login).filter(a -> a.enabled() && a.identity().rawPassword().equals(password))
                .map(a -> token(a.id().toString(), properties.issuer(), properties.audience(),
                        Instant.now().plusSeconds(900)));
    }

    public UUID idOf(String login) {
        return byLogin(login).orElseThrow().id();
    }

    public int size() {
        return accounts.size();
    }

    public void clear() {
        accounts.clear();
    }

    public String token(String subject, String issuer, String audience, Instant expiresAt) {
        JwtClaimsSet claims = JwtClaimsSet.builder().subject(subject).issuer(issuer).audience(List.of(audience))
                .issuedAt(expiresAt.minusSeconds(900)).expiresAt(expiresAt).build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(SignatureAlgorithm.RS256).build(), claims))
                .getTokenValue();
    }

    public String issuer() {
        return properties.issuer();
    }

    private Optional<Account> byLogin(String login) {
        String wanted = login.toLowerCase(Locale.ROOT);
        return accounts.values().stream()
                .filter(a -> a.identity().email().equals(wanted) || a.identity().phone().equals(wanted)).findFirst();
    }

    @Configuration(proxyBeanMethods = false)
    static class Config {

        @Bean
        @Primary
        TestIdentityProvider testIdentityProvider(IdentityProperties properties) throws Exception {
            return new TestIdentityProvider(properties);
        }

        @Bean
        @Primary
        JwtDecoder testJwtDecoder(TestIdentityProvider provider, IdentityProperties properties) {
            NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey((RSAPublicKey) provider.keys.getPublic()).build();
            decoder.setJwtValidator(JwtConfig.tokenValidator(properties));
            return decoder;
        }
    }
}
