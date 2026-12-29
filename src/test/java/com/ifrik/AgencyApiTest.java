package com.ifrik;

import static org.assertj.core.api.Assertions.assertThat;

import com.ifrik.shared.Role;
import com.ifrik.support.Api;
import com.ifrik.support.Api.Session;
import com.ifrik.support.IntegrationTest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** Super partenaires et agents, mouvements d'UV, commissions, dépôts et retraits au guichet (ADR 0004). */
class AgencyApiTest extends IntegrationTest {

    private record Desk(String id, Session session) {
        String token() {
            return session.accessToken();
        }
    }

    private Session admin;
    private Session operator;
    private Desk partner;
    private Desk agent;

    @BeforeEach
    void network() {
        admin = api.staff(Role.ADMIN);
        operator = api.staff(Role.OPERATOR);
        partner = partner("TD", 1);
        agent = agent(partner, 2);
    }

    /** Vrai après chaque test : la somme des soldes vaut 0 et chaque solde est celui de son relevé. */
    @AfterEach
    void ledgerIsBalanced() {
        assertThat(database.count("select sum(balance_xaf) from uv_account")).isZero();
        assertThat(database.count("""
                select count(*) from uv_account a where a.balance_xaf <>
                    coalesce((select sum(amount_xaf) from uv_operation where to_account_id = a.id), 0)
                    - coalesce((select sum(amount_xaf) from uv_operation where from_account_id = a.id), 0)""")).isZero();
    }

    private static Map<String, Object> newAgency(int n) {
        return Map.of("name", "Agence " + n, "city", "Ville", "manager", Map.of("email", email(n), "phone",
                "+2356700000" + n, "displayName", "Responsable " + n, "password", Api.PASSWORD));
    }

    private static String email(int n) {
        return "agence" + n + "@test.ifrik.test";
    }

    private Desk partner(String country, int n) {
        JsonNode created = api.post("/admin/super-partners", admin.accessToken(),
                Map.of("country", country, "agency", newAgency(n)), 201);
        assertThat(created.get("type").asString()).isEqualTo("SUPER_PARTNER");
        return new Desk(created.get("id").asString(), api.login(email(n), Api.PASSWORD));
    }

    private Desk agent(Desk partner, int n) {
        JsonNode created = api.post("/super-partner/agents", partner.token(), newAgency(n), 201);
        assertThat(created.get("superPartnerId").asString()).isEqualTo(partner.id());
        return new Desk(created.get("id").asString(), api.login(email(n), Api.PASSWORD));
    }

    private long balance(Desk desk) {
        return api.get("/agency/me", desk.token(), 200).get("uvBalanceXaf").asLong();
    }

    private JsonNode request(Desk desk, long amount) {
        return api.post("/agency/uv-requests", desk.token(), Map.of("amountXaf", amount, "paymentReference", "BORD-1"),
                201);
    }

    private static Map<String, Object> version(JsonNode n) {
        return Map.of("version", n.get("version").asLong());
    }

    private void issue(Desk desk, long amount) {
        JsonNode r = request(desk, amount);
        api.post("/backoffice/uv-requests/" + r.get("id").asString() + "/approve", operator.accessToken(), version(r), 200);
    }

    private static Map<String, String> key(String value) {
        return Map.of("Idempotency-Key", value);
    }

    private static void assertCode(JsonNode error, String code) {
        assertThat(error.get("code").asString()).isEqualTo(code);
    }

    @Test
    void uvGoFromIfrikToTheSuperPartnerThenToTheAgent() {
        JsonNode r = request(partner, 1_000_000);
        String path = "/backoffice/uv-requests/" + r.get("id").asString();
        assertThat(balance(partner)).isZero();
        assertThat(api.get("/backoffice/uv-requests?status=PENDING", operator.accessToken(), 200).get("totalElements")
                .asLong()).isEqualTo(1);
        // Un super partenaire ne peut pas accepter sa propre demande.
        api.post("/super-partner/uv-requests/" + r.get("id").asString() + "/approve", partner.token(), version(r), 404);
        JsonNode approved = api.post(path + "/approve", operator.accessToken(), version(r), 200);
        assertCode(api.post(path + "/approve", operator.accessToken(), version(approved), 409),
                "INVALID_STATUS_TRANSITION");
        assertThat(balance(partner)).isEqualTo(1_000_000);

        // La demande de l'agent va à son super partenaire, pas à IFRIK.
        JsonNode sub = request(agent, 300_000);
        api.post("/backoffice/uv-requests/" + sub.get("id").asString() + "/approve", operator.accessToken(), version(sub), 404);
        assertThat(api.get("/super-partner/uv-requests?status=PENDING", partner.token(), 200).get("totalElements")
                .asLong()).isEqualTo(1);
        api.post("/super-partner/uv-requests/" + sub.get("id").asString() + "/approve", partner.token(), version(sub), 200);
        assertThat(balance(partner)).isEqualTo(700_000);
        assertThat(balance(agent)).isEqualTo(300_000);

        api.post("/agency/uv-returns", agent.token(), Map.of("amountXaf", 100_000), key("retour-1"), 200);
        api.post("/agency/uv-returns", partner.token(), Map.of("amountXaf", 500_000), key("retour-1"), 200);
        assertThat(balance(partner)).isEqualTo(300_000);
        assertThat(api.get("/backoffice/uv-position", operator.accessToken(), 200).get("inCirculationXaf").asLong())
                .isEqualTo(500_000);

        JsonNode statement = api.get("/agency/uv-operations", partner.token(), 200).get("items");
        assertThat(Api.texts(statement, "type")).containsExactly("RETURN", "RETURN", "SUPPLY", "ISSUE");
        assertThat(Api.texts(statement, "counterparty")).containsExactly("IFRIK", "AGT-0002 Agence 2", "AGT-0002 Agence 2", "IFRIK");
        assertThat(statement.get(2).get("amountXaf").asLong()).isEqualTo(-300_000);
        assertThat(statement.get(0).get("balanceAfterXaf").asLong()).isEqualTo(300_000);

        database.awaitEventsProcessed();
        assertThat(Api.texts(api.get("/notifications", partner.token(), 200).get("items"), "type"))
                .containsExactly("UV_REQUEST_APPROVED");
    }

    @Test
    void refusalNeedsAReasonAndMovesNothing() {
        JsonNode r = request(partner, 1_000);
        String path = "/backoffice/uv-requests/" + r.get("id").asString() + "/reject";
        assertCode(api.post(path, operator.accessToken(), version(r), 422), "REASON_REQUIRED");
        JsonNode rejected = api.post(path, operator.accessToken(),
                Map.of("version", r.get("version").asLong(), "reason", "Versement introuvable"), 200);
        assertThat(rejected.get("status").asString()).isEqualTo("REJECTED");
        assertThat(balance(partner)).isZero();
    }

    @Test
    void aSuperPartnerCannotOverspendNorReachTheAgentsOfAnother() {
        issue(partner, 1_000);
        Desk otherAgent = agent(partner("CM", 3), 4);
        assertCode(api.post("/super-partner/uv-supplies", partner.token(), Map.of("agentId", agent.id(), "amountXaf", 1_001),
                key("a"), 422), "INSUFFICIENT_UV");
        assertCode(api.post("/super-partner/uv-supplies", partner.token(), Map.of("agentId", agent.id(), "amountXaf", -5),
                key("b"), 422), "AMOUNT_OUT_OF_RANGE");
        api.post("/super-partner/uv-supplies", partner.token(), Map.of("agentId", otherAgent.id(), "amountXaf", 1), key("c"), 404);
        api.post("/super-partner/uv-supplies", partner.token(), Map.of("agentId", agent.id(), "amountXaf", 1), 400);
        assertThat(balance(partner)).isEqualTo(1_000);
        api.get("/backoffice/agencies", partner.token(), 403);
        assertThat(api.get("/backoffice/agencies?country=td", operator.accessToken(), 200).get("totalElements").asLong())
                .isEqualTo(2);
    }

    @Test
    void replayedOrSimultaneousTransfersMoveUvOnlyOnce() throws Exception {
        issue(partner, 1_000);
        Map<String, Object> body = Map.of("agentId", agent.id(), "amountXaf", 600);
        assertThat(inParallel(() -> api.postRaw("/super-partner/uv-supplies", partner.token(), body, key("double-clic")).status()))
                .containsOnly(200);
        assertThat(balance(partner)).isEqualTo(400);
        assertCode(api.post("/super-partner/uv-supplies", partner.token(), Map.of("agentId", agent.id(), "amountXaf", 1),
                key("double-clic"), 422), "IDEMPOTENCY_KEY_REUSED");

        // Clés différentes : 400 UV ne permettent qu'un seul mouvement de 300.
        assertThat(inParallel(() -> api.postRaw("/super-partner/uv-supplies", partner.token(),
                Map.of("agentId", agent.id(), "amountXaf", 300), key(UUID.randomUUID().toString())).status()))
                .containsOnlyOnce(200).contains(422);
        assertThat(balance(partner)).isEqualTo(100);
    }

    private static List<Integer> inParallel(Callable<Integer> call) throws Exception {
        try (ExecutorService pool = Executors.newFixedThreadPool(6)) {
            List<Integer> results = new ArrayList<>();
            for (var future : pool.invokeAll(java.util.Collections.nCopies(6, call))) {
                results.add(future.get());
            }
            return results;
        }
    }

    @Test
    void cashDepositedInTchadIsPickedUpInCameroon() {
        issue(partner, 300_000);
        supply(200_000);
        Desk douala = agent(partner("CM", 3), 4);
        Session client = api.validatedClient("TD", operator);
        JsonNode transfer = cashPickupTransfer(client, 100_000);
        String path = "/agent/transfers/" + transfer.get("reference").asString();

        assertThat(transfer.get("pickupCode").isNull()).isTrue();
        api.get(path, douala.token(), 404);
        JsonNode deposit = api.get(path, agent.token(), 200);
        assertThat(deposit.get("operation").asString()).isEqualTo("CASH_IN");
        assertThat(deposit.get("cashXaf").asLong()).isEqualTo(101_500);
        assertThat(deposit.get("beneficiaryFullName").isNull()).isTrue();

        // Un super partenaire ne sert pas de client. Un agent sans UV ne fait bouger ni le statut ni les soldes.
        api.post(path + "/cash-in", partner.token(), received(deposit, 101_500), 403);
        Desk poor = agent(partner, 5);
        allowCashCollection(poor);
        allowCashCollection(agent);
        assertCode(api.post(path + "/cash-in", poor.token(), received(deposit, 101_500), 422), "INSUFFICIENT_UV");
        assertThat(api.post(path + "/cash-in", agent.token(), received(deposit, 101_500), 200).get("status").asString())
                .isEqualTo("DEPOSIT_CONFIRMED");
        api.post(path + "/cash-in", agent.token(), received(deposit, 101_500), 409);
        assertThat(balance(agent)).isEqualTo(98_500);

        JsonNode mine = api.get("/transfers/" + transfer.get("id").asString(), client.accessToken(), 200);
        String code = mine.get("pickupCode").asString();
        assertThat(code).matches("\\d{8}");
        api.get(path, douala.token(), 404);
        JsonNode processing = api.staffAction(operator, mine, "start-processing", null, 200);
        assertThat(processing.get("pickupCode").isNull()).isTrue();

        JsonNode payout = api.get(path, douala.token(), 200);
        assertThat(payout.get("cashXaf").asLong()).isEqualTo(100_000);
        assertThat(payout.get("beneficiaryFullName").asString()).isEqualTo("Bénéficiaire Test");
        api.post(path + "/cash-out", agent.token(), cashOut(payout, code), 404);
        JsonNode paid = api.post(path + "/cash-out", douala.token(), cashOut(payout, code), 200);
        assertThat(paid.get("status").asString()).isEqualTo("PAID");
        api.post(path + "/cash-out", douala.token(), cashOut(payout, code), 404);
        assertThat(balance(douala)).isEqualTo(100_000);
        // Commissions fictives du barème : dépôt 0,30 % et 0,10 % de 101 500, retrait 0,50 % de 100 000.
        assertThat(commission(agent)).isEqualTo(304);
        assertThat(commission(partner)).isEqualTo(101);
        assertThat(commission(douala)).isEqualTo(500);
        api.post("/agency/commission-payouts", douala.token(), Map.of("amountXaf", 501), key("c"), 422);
        api.post("/agency/commission-payouts", douala.token(), Map.of("amountXaf", 500), key("d"), 200);
        assertThat(balance(douala)).isEqualTo(100_500);
        assertThat(commission(douala)).isZero();

        JsonNode detail = api.get("/backoffice/transfers/" + transfer.get("id").asString(), operator.accessToken(), 200);
        assertThat(Api.texts(detail.get("timeline"), "actor")).containsExactly("CLIENT", "AGENCY", "STAFF", "AGENCY");
        assertThat(detail.get("paidAt").isNull()).isFalse();
        api.get("/transfers/" + transfer.get("id").asString() + "/receipt", client.accessToken(), 200);
    }

    @Test
    void wrongPickupCodesAreCountedThenBlockTheWithdrawal() {
        issue(partner, 300_000);
        supply(200_000);
        Desk douala = agent(partner("CM", 3), 4);
        Session client = api.validatedClient("TD", operator);
        JsonNode transfer = cashPickupTransfer(client, 100_000);
        String path = "/agent/transfers/" + transfer.get("reference").asString();
        allowCashCollection(agent);
        api.post(path + "/cash-in", agent.token(), received(transfer, 101_500), 200);
        JsonNode mine = api.get("/transfers/" + transfer.get("id").asString(), client.accessToken(), 200);
        String code = mine.get("pickupCode").asString();
        api.staffAction(operator, mine, "start-processing", null, 200);
        JsonNode payout = api.get(path, douala.token(), 200);

        String wrong = code.equals("00000000") ? "00000001" : "00000000";
        for (int i = 0; i < 5; i++) {
            assertCode(api.post(path + "/cash-out", douala.token(), cashOut(payout, wrong), 422), "INVALID_PICKUP_CODE");
        }
        assertCode(api.post(path + "/cash-out", douala.token(), cashOut(payout, code), 409), "PICKUP_CODE_LOCKED");
        assertThat(balance(douala)).isZero();
        // IFRIK peut toujours terminer le transfert.
        JsonNode staffView = api.get("/backoffice/transfers/" + transfer.get("id").asString(), operator.accessToken(), 200);
        api.staffAction(operator, staffView, "mark-paid", null, 200);
    }

    @Test
    void ifrikManagesSuperPartnersAndEachOneManagesOnlyItsAgents() {
        Desk rival = partner("TD", 3);
        api.get("/super-partner/agents/" + agent.id(), rival.token(), 404);
        api.patch("/super-partner/agents/" + agent.id(), rival.token(), Map.of("status", "SUSPENDED", "version", 0), 404);
        // Ni IFRIK ni un agent ne gère un agent.
        api.post("/super-partner/agents", admin.accessToken(), newAgency(6), 403);
        api.post("/super-partner/agents", agent.token(), newAgency(6), 403);
        api.patch("/admin/super-partners/" + agent.id(), admin.accessToken(), Map.of("status", "SUSPENDED", "version", 0), 404);
        api.post("/backoffice/super-partners/" + agent.id() + "/uv-issues", operator.accessToken(),
                Map.of("amountXaf", 10, "paymentReference", "V"), key("x"), 404);

        api.patch("/super-partner/agents/" + agent.id(), partner.token(), Map.of("status", "SUSPENDED", "version", 0), 200);
        assertCode(api.post("/agency/uv-requests", agent.token(), Map.of("amountXaf", 10), 403), "AGENCY_SUSPENDED");
        api.post("/agency/uv-requests", partner.token(), Map.of("amountXaf", 10), 201);
    }

    @Test
    void ifrikSellsUvDirectlyAndALowBalanceWarnsTheAgentAndItsPartner() {
        Map<String, Object> sale = Map.of("amountXaf", 1_000_000, "paymentReference", "VERSEMENT-1");
        String path = "/backoffice/super-partners/" + partner.id() + "/uv-issues";
        api.post(path, operator.accessToken(), sale, key("vente"), 200);
        api.post(path, operator.accessToken(), sale, key("vente"), 200);
        assertThat(balance(partner)).isEqualTo(1_000_000);
        supply(1_000);
        api.patch("/agency/me", agent.token(), Map.of("lowBalanceThresholdXaf", 500, "version", 0), 200);
        api.post("/agency/uv-returns", agent.token(), Map.of("amountXaf", 400), key("r1"), 200);
        api.post("/agency/uv-returns", agent.token(), Map.of("amountXaf", 200), key("r2"), 200);
        api.post("/agency/uv-returns", agent.token(), Map.of("amountXaf", 100), key("r3"), 200);
        database.awaitEventsProcessed();
        for (Desk desk : List.of(agent, partner)) {
            assertThat(Api.texts(api.get("/notifications", desk.token(), 200).get("items"), "type"))
                    .containsExactly("UV_BALANCE_LOW", "UV_RECEIVED");
        }
    }

    @Test
    void suspendingASuperPartnerAlsoBlocksItsAgents() {
        issue(partner, 1_000);
        Map<String, Object> body = Map.of("status", "SUSPENDED", "version", 0);
        api.patch("/admin/super-partners/" + partner.id(), operator.accessToken(), body, 403);
        api.patch("/admin/super-partners/" + partner.id(), admin.accessToken(), body, 200);
        for (Desk desk : List.of(partner, agent)) {
            assertCode(api.post("/agency/uv-requests", desk.token(), Map.of("amountXaf", 10), 403), "AGENCY_SUSPENDED");
        }
        assertThat(balance(partner)).isEqualTo(1_000);
    }

    private void supply(long amount) {
        api.post("/super-partner/uv-supplies", partner.token(), Map.of("agentId", agent.id(), "amountXaf", amount),
                key("supply-" + amount), 200);
    }

    private long commission(Desk desk) {
        return api.get("/agency/me", desk.token(), 200).get("commissionBalanceXaf").asLong();
    }

    private void allowCashCollection(Desk desk) {
        api.put("/admin/agencies/" + desk.id() + "/permissions", admin.accessToken(),
                Map.of("permissions", List.of("CASH_COLLECTION"), "version", 0), 200);
    }

    private static Map<String, Object> received(JsonNode transfer, long amount) {
        return Map.of("version", transfer.get("version").asLong(), "receivedXaf", amount);
    }

    private static Map<String, Object> cashOut(JsonNode transfer, String code) {
        return Map.of("version", transfer.get("version").asLong(), "pickupCode", code);
    }

    private JsonNode cashPickupTransfer(Session client, long amount) {
        UUID point = UUID.randomUUID();
        database.jdbc().update("insert into payout_point (id, country, name, city, address, active) "
                + "values (?, 'CM', 'Agence Akwa', 'Douala', 'Rue 1', true)", point);
        Map<String, Object> body = api.transferRequest("TD", "CM", amount, amount + amount * 150 / 10_000);
        @SuppressWarnings("unchecked")
        Map<String, Object> beneficiary = (Map<String, Object>) body.get("beneficiary");
        beneficiary.put("payoutMethod", "CASH_PICKUP");
        beneficiary.put("payoutDetails", Map.of("payoutPointId", point.toString()));
        return api.post("/transfers", client.accessToken(), body, 201);
    }
}
