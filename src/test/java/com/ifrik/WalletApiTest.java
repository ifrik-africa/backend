package com.ifrik;

import static org.assertj.core.api.Assertions.assertThat;

import com.ifrik.shared.Role;
import com.ifrik.support.Api;
import com.ifrik.support.Api.Session;
import com.ifrik.support.IntegrationTest;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** Portefeuille client : PIN, dépôt, retrait, envoi, paiement marchand, plafonds (ADR 0004). */
class WalletApiTest extends IntegrationTest {

    private static final String PIN = "48263";
    private static final String WRONG = "11223";

    private Session admin;
    private Session operator;
    private Session agent;
    private Session alice;
    private Session bob;

    @BeforeEach
    void network() {
        admin = api.staff(Role.ADMIN);
        operator = api.staff(Role.OPERATOR);
        JsonNode partner = api.post("/admin/super-partners", admin.accessToken(),
                Map.of("country", "CM", "agency", agency("p", "+237670000001")), 201);
        Session partnerSession = api.login("p@test.ifrik.test", Api.PASSWORD);
        JsonNode created = api.post("/super-partner/agents", partnerSession.accessToken(), agency("a", "+237670000002"), 201);
        agent = api.login("a@test.ifrik.test", Api.PASSWORD);
        api.post("/backoffice/super-partners/" + partner.get("id").asString() + "/uv-issues", operator.accessToken(),
                Map.of("amountXaf", 50_000_000, "paymentReference", "V"), key(), 200);
        api.post("/super-partner/uv-supplies", partnerSession.accessToken(),
                Map.of("agentId", created.get("id").asString(), "amountXaf", 40_000_000), key(), 200);
        alice = wallet("CM");
        bob = wallet("CM");
    }

    @AfterEach
    void ledgerIsBalanced() {
        assertThat(database.count("select sum(balance_xaf) from uv_account")).isZero();
    }

    private static Map<String, Object> agency(String name, String phone) {
        return Map.of("name", name, "city", "Douala", "manager", Map.of("email", name + "@test.ifrik.test", "phone",
                phone, "displayName", name, "password", Api.PASSWORD));
    }

    private Session wallet(String country) {
        Session client = api.validatedClient(country, operator);
        api.post("/wallet", client.accessToken(), Map.of("pin", PIN), 201);
        return client;
    }

    private static Map<String, String> key() {
        return Map.of("Idempotency-Key", UUID.randomUUID().toString());
    }

    private JsonNode deposit(Session to, long amount, int status) {
        return api.post("/agent/wallets/deposits", agent.accessToken(), Map.of("phone", to.phone(), "amountXaf", amount),
                key(), status);
    }

    private long balance(Session client) {
        return api.get("/wallet", client.accessToken(), 200).get("balanceXaf").asLong();
    }

    private static Map<String, Object> send(Session to, long amount, String pin) {
        return Map.of("phone", to.phone(), "amountXaf", amount, "pin", pin);
    }

    private JsonNode withdrawal(long amount) {
        return api.post("/agent/wallets/withdrawals", agent.accessToken(),
                Map.of("phone", alice.phone(), "amountXaf", amount), 201);
    }

    private static void assertCode(JsonNode error, String code) {
        assertThat(error.get("code").asString()).isEqualTo(code);
    }

    @Test
    void aWalletNeedsAValidatedKycAndASafePin() {
        Session unknown = api.registerClient("CM");
        assertThat(api.get("/wallet", unknown.accessToken(), 409).get("code").asString()).isEqualTo("WALLET_NOT_ACTIVATED");
        assertCode(api.post("/wallet", unknown.accessToken(), Map.of("pin", PIN), 403), "KYC_NOT_VALIDATED");
        Session client = api.validatedClient("CM", operator);
        for (String weak : List.of("1234", "12345", "98765", "00000", "abcde")) {
            assertCode(api.post("/wallet", client.accessToken(), Map.of("pin", weak), 400), "VALIDATION_ERROR");
        }
        api.post("/wallet", alice.accessToken(), Map.of("pin", PIN), 409);
        api.get("/wallet", agent.accessToken(), 403);
    }

    @Test
    void depositThenWithdrawalConfirmedByTheClient() {
        deposit(alice, 100_000, 200);
        assertThat(balance(alice)).isEqualTo(100_000);

        JsonNode w = withdrawal(50_000);
        // Barème fictif du Cameroun : frais 1,5 % = 750, taxe 0,2 % + 4 F = 104.
        assertThat(w.get("feeXaf").asLong()).isEqualTo(750);
        assertThat(w.get("taxXaf").asLong()).isEqualTo(104);
        String path = "/wallet/withdrawals/" + w.get("id").asString();
        Map<String, Object> confirm = Map.of("version", w.get("version").asLong(), "pin", PIN);
        api.post(path + "/confirm", bob.accessToken(), confirm, 404);
        assertThat(balance(alice)).isEqualTo(100_000);
        assertThat(api.post(path + "/confirm", alice.accessToken(), confirm, 200).get("status").asString())
                .isEqualTo("CONFIRMED");
        api.post(path + "/confirm", alice.accessToken(), confirm, 409);
        assertThat(balance(alice)).isEqualTo(49_146);

        JsonNode desk = api.get("/agency/me", agent.accessToken(), 200);
        assertThat(desk.get("uvBalanceXaf").asLong()).isEqualTo(39_950_000);
        assertThat(desk.get("commissionBalanceXaf").asLong()).isEqualTo(300 + 250);
        assertThat(api.get("/backoffice/uv-position", operator.accessToken(), 200).get("taxesXaf").asLong()).isEqualTo(104);

        database.awaitEventsProcessed();
        assertThat(Api.texts(api.get("/notifications", alice.accessToken(), 200).get("items"), "type"))
                .contains("WALLET_DEPOSIT_RECEIVED", "WALLET_WITHDRAWAL_TO_CONFIRM");
        assertThat(Api.texts(api.get("/notifications", agent.accessToken(), 200).get("items"), "type"))
                .contains("WALLET_WITHDRAWAL_CONFIRMED");
    }

    @Test
    void aRefusedOrExpiredWithdrawalMovesNothing() {
        deposit(alice, 100_000, 200);
        JsonNode refused = withdrawal(1_000);
        api.post("/wallet/withdrawals/" + refused.get("id").asString() + "/refuse", alice.accessToken(),
                Map.of("version", refused.get("version").asLong()), 200);
        JsonNode late = withdrawal(2_000);
        database.jdbc().update("update wallet_withdrawal set expires_at = now() - interval '1 second' where id = ?",
                UUID.fromString(late.get("id").asString()));
        assertCode(api.post("/wallet/withdrawals/" + late.get("id").asString() + "/confirm", alice.accessToken(),
                Map.of("version", late.get("version").asLong(), "pin", PIN), 409), "INVALID_STATUS_TRANSITION");
        assertThat(Api.texts(api.get("/agent/wallets/withdrawals", agent.accessToken(), 200).get("items"), "status"))
                .containsExactly("EXPIRED", "REFUSED");
        assertThat(balance(alice)).isEqualTo(100_000);
    }

    @Test
    void sendingMoneyShowsTheCostThenMovesItOnlyOnce() throws Exception {
        deposit(alice, 100_000, 200);
        JsonNode quote = api.post("/wallet/transfers/quote", alice.accessToken(),
                Map.of("phone", bob.phone(), "amountXaf", 10_000), 200);
        assertThat(quote.get("totalXaf").asLong()).isEqualTo(10_024);
        assertThat(quote.get("recipientName").asString()).startsWith("Client");

        Map<String, String> key = key();
        try (ExecutorService pool = Executors.newFixedThreadPool(5)) {
            for (var f : pool.invokeAll(Collections.nCopies(5, () -> api.postRaw("/wallet/transfers",
                    alice.accessToken(), send(bob, 10_000, PIN), key).status()))) {
                assertThat(f.get()).isEqualTo(200);
            }
        }
        assertThat(balance(alice)).isEqualTo(89_976);
        assertThat(balance(bob)).isEqualTo(10_000);
        assertCode(api.post("/wallet/transfers", alice.accessToken(), send(bob, 20_000, PIN), key, 422),
                "IDEMPOTENCY_KEY_REUSED");

        // Le solde couvre le montant mais pas la taxe : rien ne bouge.
        assertCode(api.post("/wallet/transfers", alice.accessToken(), send(bob, 89_976, PIN), key(), 422), "INSUFFICIENT_FUNDS");
        api.post("/wallet/transfers", alice.accessToken(), send(alice, 1_000, PIN), key(), 400);
        api.post("/wallet/transfers", alice.accessToken(), send(wallet("TD"), 1_000, PIN), key(), 404);
        assertThat(balance(alice)).isEqualTo(89_976);
        JsonNode statement = api.get("/wallet/operations", alice.accessToken(), 200).get("items");
        assertThat(Api.texts(statement, "type")).containsExactly("TAX", "P2P", "DEPOSIT");
        assertThat(statement.get(0).get("operationId")).isEqualTo(statement.get(1).get("operationId"));
    }

    @Test
    void threeWrongPinsBlockTheWalletUntilIfrikResetsIt() {
        deposit(alice, 10_000, 200);
        assertThat(api.post("/wallet/transfers", alice.accessToken(), send(bob, 1_000, WRONG), key(), 422)
                .get("attemptsLeft").asInt()).isEqualTo(2);
        assertCode(api.post("/wallet/transfers", alice.accessToken(), send(bob, 1_000, WRONG), key(), 422), "INVALID_PIN");
        assertCode(api.post("/wallet/transfers", alice.accessToken(), send(bob, 1_000, WRONG), key(), 409), "PIN_BLOCKED");
        assertCode(api.post("/wallet/transfers", alice.accessToken(), send(bob, 1_000, PIN), key(), 409), "PIN_BLOCKED");
        assertThat(balance(alice)).isEqualTo(10_000);

        assertThat(api.post("/backoffice/wallets/" + alice.userId() + "/reset-pin", operator.accessToken(), null, 200)
                .get("pinStatus").asString()).isEqualTo("TO_CHOOSE");
        api.put("/wallet/pin", alice.accessToken(), Map.of("newPin", "73915"), 200);
        api.post("/wallet/transfers", alice.accessToken(), send(bob, 1_000, "73915"), key(), 200);
        api.put("/wallet/pin", alice.accessToken(), Map.of("currentPin", WRONG, "newPin", PIN), 422);
    }

    @Test
    void merchantPaymentAndIfrikTransferPaidFromTheWallet() {
        JsonNode merchant = api.post("/admin/merchants", admin.accessToken(),
                Map.of("name", "Boutique", "ownerPhone", bob.phone()), 201);
        String code = merchant.get("code").asString();
        assertThat(code).isEqualTo("100001");
        deposit(alice, 200_000, 200);
        assertThat(api.post("/wallet/payments/quote", alice.accessToken(), Map.of("merchantCode", code, "amountXaf", 5_000),
                200).get("recipientName").asString()).isEqualTo("Boutique");
        api.post("/wallet/payments", alice.accessToken(),
                Map.of("merchantCode", code, "amountXaf", 5_000, "reference", "FACT-9", "pin", PIN), key(), 200);
        assertThat(balance(bob)).isEqualTo(5_000);
        assertThat(api.get("/wallet/operations", bob.accessToken(), 200).get("items").get(0).get("reference").asString())
                .isEqualTo("100001 FACT-9");
        api.patch("/admin/merchants/" + merchant.get("id").asString(), admin.accessToken(),
                Map.of("active", false, "version", merchant.get("version").asLong()), 200);
        api.post("/wallet/payments", alice.accessToken(), Map.of("merchantCode", code, "amountXaf", 5_000, "pin", PIN),
                key(), 404);

        JsonNode transfer = api.createTransfer(alice, "CM", "TD", 100_000);
        String path = "/wallet/ifrik-transfers/" + transfer.get("id").asString() + "/pay";
        Map<String, Object> pay = Map.of("version", transfer.get("version").asLong(), "pin", PIN);
        api.post(path, bob.accessToken(), pay, 404);
        api.post(path, alice.accessToken(), pay, 200);
        api.post(path, alice.accessToken(), pay, 409);
        assertThat(balance(alice)).isEqualTo(195_000 - transfer.get("totalXaf").asLong());
        assertThat(api.get("/transfers/" + transfer.get("id").asString(), alice.accessToken(), 200).get("status")
                .asString()).isEqualTo("DEPOSIT_CONFIRMED");
        // Sans solde, le transfert reste à payer.
        JsonNode big = api.createTransfer(alice, "CM", "TD", 1_000_000);
        api.post("/wallet/ifrik-transfers/" + big.get("id").asString() + "/pay", alice.accessToken(),
                Map.of("version", big.get("version").asLong(), "pin", PIN), 422);
        assertThat(api.get("/transfers/" + big.get("id").asString(), alice.accessToken(), 200).get("status").asString())
                .isEqualTo("PENDING_DEPOSIT");
    }

    @Test
    void limitsProtectTheWallet() {
        for (int i = 0; i < 10; i++) {
            deposit(alice, 1_000_000, 200);
        }
        assertCode(deposit(alice, 100, 422), "LIMIT_EXCEEDED");
        assertCode(deposit(bob, 1_000_001, 422), "AMOUNT_OUT_OF_RANGE");
        api.post("/wallet/transfers", alice.accessToken(), send(bob, 1_000_000, PIN), key(), 200);
        api.post("/wallet/transfers", alice.accessToken(), send(bob, 1_000_000, PIN), key(), 200);
        assertCode(api.post("/wallet/transfers", alice.accessToken(), send(bob, 500_001, PIN), key(), 422), "LIMIT_EXCEEDED");
        api.post("/wallet/transfers", alice.accessToken(), send(bob, 500_000, PIN), key(), 200);
    }

    @Test
    void aSuspendedWalletCanNeitherSendNorReceive() {
        deposit(alice, 10_000, 200);
        JsonNode view = api.get("/backoffice/wallets/" + alice.userId(), operator.accessToken(), 200);
        api.patch("/backoffice/wallets/" + alice.userId(), operator.accessToken(),
                Map.of("status", "SUSPENDED", "version", view.get("version").asLong()), 200);
        assertCode(api.post("/wallet/transfers", alice.accessToken(), send(bob, 1_000, PIN), key(), 403), "WALLET_SUSPENDED");
        deposit(alice, 1_000, 404);
    }

    @Test
    void theAdminChangesATariffAndItAppliesAtOnce() {
        JsonNode p2p = null;
        for (JsonNode t : api.get("/backoffice/uv-tariffs", operator.accessToken(), 200)) {
            if (t.get("country").asString().equals("CM") && t.get("type").asString().equals("P2P")) {
                p2p = t;
            }
        }
        Map<String, Object> body = new HashMap<>(Map.of("minAmountXaf", 100, "maxAmountXaf", 500_000, "feeRateBp", 100,
                "feeMinXaf", 50, "feeMaxXaf", 1_000, "taxRateBp", 0, "taxFlatXaf", 0, "agentCommissionBp", 0,
                "superPartnerCommissionBp", 0, "version", p2p.get("version").asLong()));
        String path = "/admin/uv-tariffs/" + p2p.get("id").asString();
        try {
            api.put(path, operator.accessToken(), body, 403);
            body.put("feeMaxXaf", 10);
            api.put(path, admin.accessToken(), body, 400);
            body.put("feeMaxXaf", 1_000);
            api.put(path, admin.accessToken(), body, 200);
            for (var expected : Map.of(1_000, 50, 20_000, 200, 500_000, 1_000).entrySet()) {
                assertThat(api.post("/wallet/transfers/quote", alice.accessToken(),
                        Map.of("phone", bob.phone(), "amountXaf", expected.getKey()), 200).get("feeXaf").asInt())
                        .isEqualTo(expected.getValue());
            }
        } finally {
            database.jdbc().update("update uv_tariff set max_amount_xaf = 1000000, fee_rate_bp = 0, fee_min_xaf = 0, "
                    + "fee_max_xaf = 0, tax_rate_bp = 20, tax_flat_xaf = 4 where country = 'CM' and type = 'P2P'");
        }
    }
}
