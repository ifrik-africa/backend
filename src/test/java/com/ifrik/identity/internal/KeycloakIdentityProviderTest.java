package com.ifrik.identity.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withCreatedEntity;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.ifrik.shared.ApiException;
import com.ifrik.shared.ErrorCode;
import java.net.URI;
import java.time.Clock;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseActions;
import org.springframework.web.client.RestClient;

/** Requêtes envoyées à l'API d'administration de Keycloak et traduction de ses erreurs. */
class KeycloakIdentityProviderTest {

    private static final String USERS = "http://keycloak:8080/admin/realms/ifrik/users";
    private static final IdentityProvider.NewIdentity AWA = new IdentityProvider.NewIdentity("awa@example.com",
            "+23566000001", "Awa Marie Test", "Mot-de-passe-1");

    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer keycloak = MockRestServiceServer.bindTo(builder).build();
    private final KeycloakIdentityProvider provider = new KeycloakIdentityProvider(builder,
            new IdentityProperties("http://localhost:8081", "http://keycloak:8080", "ifrik", "ifrik-api", "ifrik-api",
                    "secret-de-test"), Clock.systemUTC());

    private void expectToken() {
        keycloak.expect(requestTo("http://keycloak:8080/realms/ifrik/protocol/openid-connect/token"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("grant_type=client_credentials")))
                .andRespond(withSuccess("{\"access_token\":\"jeton\",\"expires_in\":300}", MediaType.APPLICATION_JSON));
    }

    private ResponseActions expect(HttpMethod method, String uri) {
        return keycloak.expect(requestTo(uri)).andExpect(method(method))
                .andExpect(header("Authorization", "Bearer jeton"));
    }

    @Test
    void createsAUserWhoCanLogInByPhoneOrEmail() {
        UUID id = UUID.randomUUID();
        expectToken();
        expect(HttpMethod.POST, USERS)
                .andExpect(jsonPath("$.username").value("+23566000001"))
                .andExpect(jsonPath("$.email").value("awa@example.com"))
                .andExpect(jsonPath("$.firstName").value("Awa Marie"))
                .andExpect(jsonPath("$.lastName").value("Test"))
                .andExpect(jsonPath("$.credentials[0].temporary").value(false))
                .andRespond(withCreatedEntity(URI.create("http://localhost:8081/admin/realms/ifrik/users/" + id)));
        assertThat(provider.create(AWA)).isEqualTo(id);
        keycloak.verify();
    }

    @Test
    void disablingKeepsTheProfileAndClosesSessions() {
        UUID id = UUID.randomUUID();
        expectToken();
        expect(HttpMethod.GET, USERS + "/" + id).andRespond(withSuccess(
                "{\"username\":\"+23566000001\",\"email\":\"awa@example.com\",\"enabled\":true}",
                MediaType.APPLICATION_JSON));
        expect(HttpMethod.PUT, USERS + "/" + id).andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.email").value("awa@example.com"))
                .andRespond(withStatus(HttpStatus.NO_CONTENT));
        expect(HttpMethod.POST, USERS + "/" + id + "/logout").andRespond(withStatus(HttpStatus.NO_CONTENT));
        provider.setEnabled(id, false);
        keycloak.verify();
    }

    @Test
    void deletingAMissingUserIsNotAnError() {
        UUID id = UUID.randomUUID();
        expectToken();
        expect(HttpMethod.DELETE, USERS + "/" + id).andRespond(withStatus(HttpStatus.NOT_FOUND));
        provider.delete(id);
        keycloak.verify();
    }

    @Test
    void translatesKeycloakErrors() {
        expectToken();
        expect(HttpMethod.POST, USERS).andRespond(withStatus(HttpStatus.CONFLICT));
        expect(HttpMethod.POST, USERS).andRespond(withStatus(HttpStatus.BAD_REQUEST));
        expect(HttpMethod.POST, USERS).andRespond(withServerError());
        for (ErrorCode expected : new ErrorCode[] {ErrorCode.CONFLICT, ErrorCode.VALIDATION_ERROR,
                ErrorCode.IDENTITY_PROVIDER_UNAVAILABLE}) {
            assertThatThrownBy(() -> provider.create(AWA)).isInstanceOf(ApiException.class)
                    .extracting(e -> ((ApiException) e).code()).isEqualTo(expected);
        }
    }
}
