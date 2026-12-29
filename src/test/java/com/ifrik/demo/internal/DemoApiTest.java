package com.ifrik.demo.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.ifrik.identity.internal.TestIdentityProvider;
import com.ifrik.support.Api;
import com.ifrik.support.Api.Session;
import com.ifrik.support.IntegrationTest;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import tools.jackson.databind.JsonNode;

/** Profil demo : jeu de données (AC-16) et remise à zéro (AC-20). */
@ActiveProfiles("demo")
@TestPropertySource(properties = {
        "ifrik.demo.client-password=" + DemoApiTest.CLIENT_PASSWORD,
        "ifrik.demo.operator-password=" + DemoApiTest.OPERATOR_PASSWORD,
        "ifrik.demo.agent-password=" + DemoApiTest.AGENT_PASSWORD,
        "ifrik.demo.admin-password=" + DemoApiTest.ADMIN_PASSWORD,
        "ifrik.demo.wallet-pin=" + DemoApiTest.WALLET_PIN,
        "ifrik.demo.reset-enabled=true"})
class DemoApiTest extends IntegrationTest {

    static final String CLIENT_PASSWORD = "Client-demo-test-1";
    static final String OPERATOR_PASSWORD = "Operateur-demo-test-1";
    static final String AGENT_PASSWORD = "Agent-demo-test-1";
    static final String WALLET_PIN = "48263";
    static final String ADMIN_PASSWORD = "Admin-demo-test-1";

    @Autowired
    TestIdentityProvider provider;

    @Autowired
    DemoResetService reset;

    @BeforeEach
    void loadDemo() {
        // La base a été vidée par la classe parente : on recharge le jeu comme le ferait la remise à zéro.
        reset.reset();
        database.awaitEventsProcessed();
    }

    @Test
    void demoDataMatchesTheModel() {
        Session operator = api.login(DemoDataLoader.OPERATOR_EMAIL, OPERATOR_PASSWORD);
        Session jean = api.login(DemoDataLoader.JEAN_EMAIL, CLIENT_PASSWORD);
        Session amina = api.login(DemoDataLoader.AMINA_EMAIL, CLIENT_PASSWORD);
        api.login(DemoDataLoader.ADMIN_EMAIL, ADMIN_PASSWORD);

        assertThat(api.get("/me", amina.accessToken(), 200).get("kycStatus").asString()).isEqualTo("SUBMITTED");
        assertThat(api.get("/me", jean.accessToken(), 200).get("kycStatus").asString()).isEqualTo("VALIDATED");

        JsonNode transfers = api.get("/transfers?sort=reference,asc", jean.accessToken(), 200);
        assertThat(Api.texts(transfers.get("items"), "reference")).containsExactly("IFK-DEMO-0001", "IFK-DEMO-0002");
        assertThat(Api.texts(transfers.get("items"), "status")).containsExactly("PAID", "PENDING_DEPOSIT");

        String paidId = transfers.get("items").get(0).get("id").asString();
        JsonNode paid = api.get("/backoffice/transfers/" + paidId, operator.accessToken(), 200);
        assertThat(paid.get("amountXaf").asLong()).isEqualTo(5_000_000);
        assertThat(paid.get("originCountry").asString()).isEqualTo("TD");
        assertThat(Api.texts(paid.get("timeline"), "toStatus")).containsExactly("PENDING_DEPOSIT", "PROOF_SUBMITTED",
                "DEPOSIT_CONFIRMED", "PROCESSING", "PAID");
        assertThat(Api.texts(paid.get("depositProofs"), "status")).containsExactly("ACCEPTED");
        String fileId = paid.get("depositProofs").get(0).get("fileId").asString();
        Api.Download file = api.download("/files/" + fileId, operator.accessToken(), 200);
        assertThat(file.content()).isEqualTo(Api.specimen("bordereau-depot.png"));
        assertThat(file.contentType()).isEqualTo("image/png");
        assertThat(file.contentDisposition()).startsWith("attachment");
        api.download("/files/" + fileId, amina.accessToken(), 404);
        api.download("/files/" + fileId, jean.accessToken(), 200);

        JsonNode instructions = api.get("/transfers/" + transfers.get("items").get(1).get("id").asString()
                + "/deposit-instructions", jean.accessToken(), 200);
        assertThat(instructions.get("deposit").get("country").asString()).isEqualTo("CM");
        assertThat(Api.texts(instructions.get("deposit").get("points"), "label")).containsExactly(
                "Banque partenaire, compte de démonstration", "Point de collecte partenaire, démo", "Mobile Money");
        assertThat(Api.texts(instructions.get("deposit").get("points"), "availability"))
                .containsExactly("AVAILABLE", "AVAILABLE", "COMING_SOON");

        JsonNode payout = api.get("/corridors", jean.accessToken(), 200);
        String tdToCm = null;
        for (JsonNode c : payout) {
            if (c.get("originCountry").asString().equals("TD")) {
                tdToCm = c.get("id").asString();
            }
        }
        JsonNode methods = api.get("/corridors/" + tdToCm + "/payout-methods", jean.accessToken(), 200);
        assertThat(Api.texts(methods, "availability")).containsOnly("AVAILABLE");

        // La séquence reprend après les deux transferts de démo.
        JsonNode created = api.createTransfer(jean, "CM", "TD", 10_000);
        assertThat(created.get("reference").asString()).isEqualTo("IFK-DEMO-0003");
    }

    @Test
    void demoNetworkAndWalletsHoldUv() {
        Session partner = api.login(DemoDataLoader.PARTNER_CM_EMAIL, AGENT_PASSWORD);
        Session agent = api.login(DemoDataLoader.AGENT_CM_EMAIL, AGENT_PASSWORD);
        Session jean = api.login(DemoDataLoader.JEAN_EMAIL, CLIENT_PASSWORD);
        Session operator = api.login(DemoDataLoader.OPERATOR_EMAIL, OPERATOR_PASSWORD);
        assertThat(api.get("/agency/me", partner.accessToken(), 200).get("uvBalanceXaf").asLong()).isEqualTo(8_000_000);
        assertThat(api.get("/agency/me", agent.accessToken(), 200).get("uvBalanceXaf").asLong()).isEqualTo(1_900_000);
        assertThat(api.get("/wallet", jean.accessToken(), 200).get("balanceXaf").asLong()).isEqualTo(100_000);
        assertThat(api.post("/wallet/payments", jean.accessToken(),
                Map.of("merchantCode", "100001", "amountXaf", 5_000, "pin", WALLET_PIN),
                Map.of("Idempotency-Key", "p1"), 200).get("balanceXaf").asLong()).isEqualTo(95_000);
        // 20 000 000 émis, plus les commissions du dépôt de démo (0,30 % et 0,10 %).
        assertThat(api.get("/backoffice/uv-position", operator.accessToken(), 200).get("inCirculationXaf").asLong())
                .isEqualTo(20_000_400);
    }

    /** Le guichet avec les comptes de démo, puis la remise à zéro : l'agence est citée par le dossier et le transfert. */
    @Test
    void theCounterWorksWithDemoAccountsAndIsClearedByTheReset() {
        Session agent = api.login(DemoDataLoader.AGENT_TD_EMAIL, AGENT_PASSWORD);
        Session operator = api.login(DemoDataLoader.OPERATOR_EMAIL, OPERATOR_PASSWORD);
        Map<String, Object> identity = api.completeDraft("TD", null, null);
        String clientId = api.post("/agent/clients", agent.accessToken(),
                Map.of("phone", "+23566000777", "identity", identity), 201).get("id").asString();
        String path = "/agent/clients/" + clientId;
        api.upload(path + "/documents", agent.accessToken(), Map.of("side", "FRONT"), Api.specimen("cni-recto.png"),
                "recto.png", Map.of(), 201);
        JsonNode card = api.upload(path + "/documents", agent.accessToken(), Map.of("side", "BACK"),
                Api.specimen("cni-verso.png"), "verso.png", Map.of(), 201);
        api.post(path + "/kyc-check", agent.accessToken(),
                Map.of("version", card.get("version").asLong(), "identityConfirmed", true), 200);
        for (JsonNode file : api.get("/backoffice/kyc-files?status=SUBMITTED", operator.accessToken(), 200).get("items")) {
            if (file.get("userId").asString().equals(clientId)) {
                api.post("/backoffice/kyc-files/" + file.get("id").asString() + "/validate", operator.accessToken(),
                        Map.of("version", file.get("version").asLong()), 200);
            }
        }
        Map<String, Object> body = api.transferRequest("TD", "CM", 100_000, 101_500);
        body.put("clientId", clientId);
        body.put("purpose", "Soutien familial");
        JsonNode request = api.post("/agent/transfer-requests", agent.accessToken(), body, 201);
        String reference = request.get("reference").asString();
        assertThat(reference).isEqualTo("IFK-DEMO-0003");
        // L'agent de démo est habilité à encaisser.
        api.post("/agent/transfers/" + reference + "/cash-in", agent.accessToken(),
                Map.of("version", request.get("version").asLong(), "receivedXaf", 101_500), 200);

        reset.reset();
        assertThat(database.count("select count(*) from transfer")).isEqualTo(2);
        assertThat(database.count("select count(*) from app_user")).isEqualTo(9);
        assertThat(database.count("select count(*) from agency_permission")).isEqualTo(2);
    }

    @Test
    void resetIsAdminOnlyAndLogsEveryoneOut() {
        Session operator = api.login(DemoDataLoader.OPERATOR_EMAIL, OPERATOR_PASSWORD);
        Session admin = api.login(DemoDataLoader.ADMIN_EMAIL, ADMIN_PASSWORD);
        api.post("/admin/demo/reset", operator.accessToken(), null, 403);

        JsonNode result = api.post("/admin/demo/reset", admin.accessToken(), null, 200);
        assertThat(result.get("status").asString()).isEqualTo("RESET");
        api.get("/me", admin.accessToken(), 401);
        assertThat(database.count("select count(*) from transfer")).isEqualTo(2);
        assertThat(database.count("select count(*) from app_user")).isEqualTo(9);
        assertThat(provider.size()).isEqualTo(9);
    }
}
