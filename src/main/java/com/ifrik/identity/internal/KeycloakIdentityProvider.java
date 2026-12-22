package com.ifrik.identity.internal;

import com.ifrik.shared.ApiException;
import com.ifrik.shared.ErrorCode;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * API d'administration de Keycloak, appelée avec le compte de service du client {@code ifrik-api} (rôle manage-users).
 * Le téléphone sert de nom d'utilisateur : Keycloak accepte ainsi la connexion par e-mail ou par téléphone.
 */
class KeycloakIdentityProvider implements IdentityProvider {

    private static final Logger log = LoggerFactory.getLogger(KeycloakIdentityProvider.class);
    private static final ParameterizedTypeReference<Map<String, Object>> JSON_OBJECT = new ParameterizedTypeReference<>() {
    };

    private record ServiceToken(String value, Instant renewAt) {
    }

    private final RestClient http;
    private final IdentityProperties properties;
    private final Clock clock;
    private ServiceToken token;

    KeycloakIdentityProvider(RestClient.Builder http, IdentityProperties properties, Clock clock) {
        this.http = http.build();
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    public UUID create(NewIdentity identity) {
        String name = identity.displayName();
        int lastSpace = name.lastIndexOf(' ');
        Map<String, Object> user = new LinkedHashMap<>();
        user.put("username", identity.phone());
        user.put("email", identity.email());
        // Keycloak exige un prénom et un nom : sans eux, il les redemande à la première connexion.
        user.put("firstName", lastSpace < 0 ? name : name.substring(0, lastSpace));
        user.put("lastName", lastSpace < 0 ? name : name.substring(lastSpace + 1));
        user.put("enabled", true);
        user.put("credentials", List.of(Map.of("type", "password", "value", identity.rawPassword(),
                "temporary", false)));
        URI location = call(() -> http.post().uri(properties.usersUri()).headers(h -> h.setBearerAuth(accessToken()))
                .contentType(MediaType.APPLICATION_JSON).body(user).retrieve().toBodilessEntity().getHeaders()
                .getLocation());
        if (location == null) {
            throw new ApiException(ErrorCode.IDENTITY_PROVIDER_UNAVAILABLE);
        }
        String path = location.getPath();
        return UUID.fromString(path.substring(path.lastIndexOf('/') + 1));
    }

    @Override
    public void setEnabled(UUID id, boolean enabled) {
        String uri = properties.usersUri() + "/" + id;
        call(() -> {
            // On renvoie la fiche complète : Keycloak pourrait effacer les champs absents.
            Map<String, Object> user = http.get().uri(uri).headers(h -> h.setBearerAuth(accessToken())).retrieve()
                    .body(JSON_OBJECT);
            user.put("enabled", enabled);
            http.put().uri(uri).headers(h -> h.setBearerAuth(accessToken())).contentType(MediaType.APPLICATION_JSON)
                    .body(user).retrieve().toBodilessEntity();
            if (!enabled) {
                http.post().uri(uri + "/logout").headers(h -> h.setBearerAuth(accessToken())).retrieve()
                        .toBodilessEntity();
            }
            return null;
        });
    }

    @Override
    public void delete(UUID id) {
        call(() -> {
            try {
                http.delete().uri(properties.usersUri() + "/" + id).headers(h -> h.setBearerAuth(accessToken()))
                        .retrieve().toBodilessEntity();
            } catch (HttpClientErrorException.NotFound e) {
                log.debug("Compte {} déjà absent de Keycloak", id);
            }
            return null;
        });
    }

    private synchronized String accessToken() {
        Instant now = clock.instant();
        if (token == null || !token.renewAt().isAfter(now)) {
            MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
            form.add("grant_type", "client_credentials");
            form.add("client_id", properties.clientId());
            form.add("client_secret", properties.clientSecret());
            Map<String, Object> body = http.post().uri(properties.tokenUri())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED).body(form).retrieve().body(JSON_OBJECT);
            long seconds = ((Number) body.get("expires_in")).longValue();
            token = new ServiceToken((String) body.get("access_token"),
                    now.plus(Duration.ofSeconds(Math.max(0, seconds - 30))));
        }
        return token.value();
    }

    private static <T> T call(Supplier<T> request) {
        try {
            return request.get();
        } catch (HttpClientErrorException.Conflict e) {
            throw new ApiException(ErrorCode.CONFLICT, "Un compte existe déjà avec cet e-mail ou ce téléphone.");
        } catch (HttpClientErrorException.BadRequest e) {
            log.warn("Compte refusé par Keycloak : {}", e.getResponseBodyAsString());
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "Le nom ou le mot de passe n'est pas accepté.");
        } catch (RestClientException e) {
            log.error("Keycloak injoignable ou mal configuré", e);
            throw new ApiException(ErrorCode.IDENTITY_PROVIDER_UNAVAILABLE);
        }
    }
}
