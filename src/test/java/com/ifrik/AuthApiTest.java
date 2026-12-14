package com.ifrik;

import static org.assertj.core.api.Assertions.assertThat;

import com.ifrik.shared.Role;
import com.ifrik.support.Api;
import com.ifrik.support.Api.Session;
import com.ifrik.support.IntegrationTest;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** Comptes, connexion, jetons (ADR 0001 : AC-1 à AC-3). */
class AuthApiTest extends IntegrationTest {

    @Test
    void registrationNormalizesEmailAndPhoneAndRefusesDuplicates() {
        JsonNode created = api.post("/auth/register", null, Map.of("firstNames", "Awa", "lastName", "Test",
                "phone", "+237 690 12 34 56", "email", "Awa.Test@Example.COM", "password", Api.PASSWORD), 201);
        String token = created.get("accessToken").asString();
        JsonNode me = api.get("/me", token, 200);
        assertThat(me.get("email").asString()).isEqualTo("awa.test@example.com");
        assertThat(me.get("phone").asString()).isEqualTo("+237690123456");
        assertThat(me.get("role").asString()).isEqualTo("CLIENT");
        assertThat(me.get("kycStatus").asString()).isEqualTo("NOT_SUBMITTED");

        JsonNode sameEmail = api.post("/auth/register", null, Map.of("firstNames", "B", "lastName", "B",
                "phone", "+237690999888", "email", "AWA.TEST@example.com", "password", Api.PASSWORD), 409);
        assertThat(sameEmail.get("code").asString()).isEqualTo("EMAIL_ALREADY_USED");
        JsonNode samePhone = api.post("/auth/register", null, Map.of("firstNames", "B", "lastName", "B",
                "phone", "00237690123456", "email", "autre@example.com", "password", Api.PASSWORD), 409);
        assertThat(samePhone.get("code").asString()).isEqualTo("PHONE_ALREADY_USED");
    }

    @Test
    void loginByEmailOrPhoneAndGenericErrorOtherwise() {
        Session client = api.registerClient("CM");
        api.login(client.email().toUpperCase(), Api.PASSWORD);
        api.login(client.phone(), Api.PASSWORD);
        JsonNode wrong = api.post("/auth/login", null, Map.of("login", client.email(), "password", "faux-mot-de-passe"), 401);
        assertThat(wrong.get("code").asString()).isEqualTo("INVALID_CREDENTIALS");
        JsonNode unknown = api.post("/auth/login", null, Map.of("login", "inconnu@example.com", "password", "x"), 401);
        assertThat(unknown.get("code").asString()).isEqualTo("INVALID_CREDENTIALS");
    }

    @Test
    void refreshRotatesAndReuseRevokesTheWholeFamily() {
        Session client = api.registerClient("TD");
        JsonNode rotated = api.post("/auth/refresh", null, Map.of("refreshToken", client.refreshToken()), 200);
        String newRefresh = rotated.get("refreshToken").asString();
        assertThat(newRefresh).isNotEqualTo(client.refreshToken());

        // Réutilisation de l'ancien jeton après le délai de grâce (0 s en test) : vol présumé, toute la famille tombe.
        JsonNode reuse = api.post("/auth/refresh", null, Map.of("refreshToken", client.refreshToken()), 401);
        assertThat(reuse.get("code").asString()).isEqualTo("INVALID_REFRESH_TOKEN");
        api.post("/auth/refresh", null, Map.of("refreshToken", newRefresh), 401);
    }

    @Test
    void logoutRevokesTheRefreshToken() {
        Session client = api.registerClient("TD");
        api.post("/auth/logout", null, Map.of("refreshToken", client.refreshToken()), 204);
        api.post("/auth/refresh", null, Map.of("refreshToken", client.refreshToken()), 401);
    }

    @Test
    void protectedRoutesNeedATokenAndTheRightRole() {
        JsonNode anonymous = api.get("/me", null, 401);
        assertThat(anonymous.get("code").asString()).isEqualTo("UNAUTHENTICATED");
        api.get("/me", "jeton-invalide", 401);

        Session client = api.registerClient("TD");
        Session operator = api.staff(Role.OPERATOR);
        assertThat(api.get("/backoffice/dashboard", client.accessToken(), 403).get("code").asString())
                .isEqualTo("ACCESS_DENIED");
        api.get("/transfers", operator.accessToken(), 403);
        api.get("/admin/users", operator.accessToken(), 403);
        api.get("/backoffice/dashboard", operator.accessToken(), 200);
    }

    @Test
    void adminCreatesOperatorsAndDisablingAnAccountCutsItsAccess() {
        Session admin = api.staff(Role.ADMIN);
        JsonNode operator = api.post("/admin/users", admin.accessToken(), Map.of("email", "nouvel.op@test.ifrik.test",
                "phone", "+23566112233", "displayName", "Nouvel opérateur", "password", Api.PASSWORD), 201);
        assertThat(operator.get("role").asString()).isEqualTo("OPERATOR");
        Session operatorSession = api.login("nouvel.op@test.ifrik.test", Api.PASSWORD);
        api.get("/backoffice/dashboard", operatorSession.accessToken(), 200);

        JsonNode disabled = api.patch("/admin/users/" + operator.get("id").asString(), admin.accessToken(),
                Map.of("enabled", false, "version", operator.get("version").asLong()), 200);
        assertThat(disabled.get("enabled").asBoolean()).isFalse();
        api.get("/backoffice/dashboard", operatorSession.accessToken(), 401);
        api.post("/auth/login", null, Map.of("login", "nouvel.op@test.ifrik.test", "password", Api.PASSWORD), 401);
    }
}
