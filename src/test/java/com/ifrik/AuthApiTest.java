package com.ifrik;

import static org.assertj.core.api.Assertions.assertThat;

import com.ifrik.identity.internal.TestIdentityProvider;
import com.ifrik.shared.Role;
import com.ifrik.support.Api;
import com.ifrik.support.Api.Session;
import com.ifrik.support.IntegrationTest;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

/** Comptes, contrôle des jetons et rôles (ADR 0003). */
class AuthApiTest extends IntegrationTest {

    @Autowired
    TestIdentityProvider provider;

    @Test
    void registrationNormalizesEmailAndPhoneAndRefusesDuplicates() {
        api.post("/auth/register", null, Map.of("firstNames", "Awa", "lastName", "Test",
                "phone", "+237 690 12 34 56", "email", "Awa.Test@Example.COM", "password", Api.PASSWORD), 201);
        JsonNode me = api.get("/me", api.login("awa.test@example.com", Api.PASSWORD).accessToken(), 200);
        assertThat(me.get("email").asString()).isEqualTo("awa.test@example.com");
        assertThat(me.get("phone").asString()).isEqualTo("+237690123456");
        assertThat(me.get("role").asString()).isEqualTo("CLIENT");
        assertThat(me.get("kycStatus").asString()).isEqualTo("NOT_SUBMITTED");
        api.login("+237690123456", Api.PASSWORD);

        JsonNode sameEmail = api.post("/auth/register", null, Map.of("firstNames", "B", "lastName", "B",
                "phone", "+237690999888", "email", "AWA.TEST@example.com", "password", Api.PASSWORD), 409);
        assertThat(sameEmail.get("code").asString()).isEqualTo("EMAIL_ALREADY_USED");
        JsonNode samePhone = api.post("/auth/register", null, Map.of("firstNames", "B", "lastName", "B",
                "phone", "00237690123456", "email", "autre@example.com", "password", Api.PASSWORD), 409);
        assertThat(samePhone.get("code").asString()).isEqualTo("PHONE_ALREADY_USED");
        assertThat(provider.size()).isEqualTo(1);
    }

    @Test
    void onlyValidTokensOfKnownUsersAreAccepted() {
        Session client = api.registerClient("TD");
        Instant later = Instant.now().plusSeconds(600);
        api.get("/me", provider.token(client.userId(), provider.issuer(), "ifrik-api", later), 200);

        JsonNode anonymous = api.get("/me", null, 401);
        assertThat(anonymous.get("code").asString()).isEqualTo("UNAUTHENTICATED");
        api.get("/me", "jeton-invalide", 401);
        api.get("/me", provider.token(client.userId(), "http://autre/realms/ifrik", "ifrik-api", later), 401);
        api.get("/me", provider.token(client.userId(), provider.issuer(), "autre-api", later), 401);
        api.get("/me", provider.token(client.userId(), provider.issuer(), "ifrik-api",
                Instant.now().minusSeconds(600)), 401);
        api.get("/me", provider.token(UUID.randomUUID().toString(), provider.issuer(), "ifrik-api", later), 401);
    }

    @Test
    void protectedRoutesNeedTheRightRole() {
        Session client = api.registerClient("TD");
        Session operator = api.staff(Role.OPERATOR);
        assertThat(api.get("/backoffice/dashboard", client.accessToken(), 403).get("code").asString())
                .isEqualTo("ACCESS_DENIED");
        api.get("/agency/me", client.accessToken(), 403);
        api.get("/agency/me", operator.accessToken(), 403);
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
        assertThat(provider.login("nouvel.op@test.ifrik.test", Api.PASSWORD)).isEmpty();
    }
}
