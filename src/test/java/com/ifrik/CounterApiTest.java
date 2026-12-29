package com.ifrik;

import static org.assertj.core.api.Assertions.assertThat;

import com.ifrik.shared.Role;
import com.ifrik.support.Api;
import com.ifrik.support.Api.Session;
import com.ifrik.support.IntegrationTest;
import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** Guichet de l'agent (ADR 0006) : fiche client, KYC manuel, demande de transfert, impression, encaissement. */
class CounterApiTest extends IntegrationTest {

    private static final String NOTICE = "DEMANDE — NE CONSTITUE PAS UNE PREUVE D'ENCAISSEMENT";
    private static final String CLIENT_PHONE = "+23566123456";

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

    // ------------------------------------------------------------------ recette

    /** Le scénario de démonstration demandé pour la recette, du client inconnu au bénéficiaire payé. */
    @Test
    void acceptanceScenarioFromUnknownClientToPaidBeneficiary() throws IOException {
        // Créer un client avec le compte Agent, joindre sa pièce et tracer le contrôle d'identité.
        assertThat(api.get("/agent/clients?q=" + CLIENT_PHONE.substring(1), agent.token(), 200)).isEmpty();
        JsonNode card = createClient(agent, CLIENT_PHONE, "TD-0001");
        String clientId = card.get("id").asString();
        assertThat(card.get("onlineAccount").asBoolean()).isFalse();
        assertThat(card.get("kyc").get("status").asString()).isEqualTo("DRAFT");
        JsonNode checked = attachAndCheck(agent, clientId);
        assertThat(checked.get("kyc").get("status").asString()).isEqualTo("SUBMITTED");
        JsonNode check = checked.get("kyc").get("check");
        assertThat(check.get("checkedByName").asString()).isEqualTo("Responsable 2");
        assertThat(check.get("agencyLabel").asString()).isEqualTo("AGT-0002 Agence 2");
        assertThat(check.get("note").asString()).isEqualTo("Pièce originale vue.");
        assertThat(check.get("checkedAt").isNull()).isFalse();

        // Droits d'approbation : l'agent n'est pas habilité, l'opérateur IFRIK l'est.
        JsonNode queued = api.get("/backoffice/kyc-files?status=SUBMITTED", operator.accessToken(), 200)
                .get("items").get(0);
        String kycId = queued.get("id").asString();
        assertCode(api.post("/agency/kyc-files/" + kycId + "/validate", agent.token(), version(queued), 403),
                "AGENCY_NOT_AUTHORIZED");
        api.post("/backoffice/kyc-files/" + kycId + "/validate", agent.token(), version(queued), 403);
        assertCode(quote(agent, clientId, 100_000, 403), "KYC_NOT_VALIDATED");
        api.post("/backoffice/kyc-files/" + kycId + "/validate", operator.accessToken(), version(queued), 200);
        JsonNode decided = api.get("/agent/clients/" + clientId, agent.token(), 200).get("kyc");
        assertThat(decided.get("status").asString()).isEqualTo("VALIDATED");
        assertThat(decided.get("decidedBy").asString()).startsWith("OPERATOR");
        assertThat(decided.get("decidedAt").isNull()).isFalse();
        assertThat(decided.get("canSendTransfer").asBoolean()).isTrue();

        // Saisir un transfert Tchad vers Cameroun : frais et total d'abord, puis une référence unique.
        JsonNode quote = quote(agent, clientId, 100_000, 200);
        assertThat(quote.get("feeXaf").asLong()).isEqualTo(1_500);
        assertThat(quote.get("totalXaf").asLong()).isEqualTo(101_500);
        JsonNode request = api.post("/agent/transfer-requests", agent.token(), cashPickup(clientId, 100_000), 201);
        String reference = request.get("reference").asString();
        assertThat(request.get("statusLabel").asString()).isEqualTo("Demande émise, non encaissée");
        assertThat(request.get("receivedXaf").isNull()).isTrue();
        assertThat(request.get("purpose").asString()).isEqualTo("Frais de scolarité");

        // Imprimer, puis retrouver la demande après reconnexion et la réimprimer.
        String original = text(print(agent, reference));
        assertThat(original).contains(NOTICE, reference, "101 500 FCFA", "Frais de scolarité", "Moussa Abakar",
                "Bénéficiaire Test", "Signature du client", "Demande émise, non encaissée", "Tchad vers Cameroun")
                .doesNotContain("DUPLICATA");
        Desk back = new Desk(agent.id(), api.login(email(2), Api.PASSWORD));
        for (String q : List.of(reference, "abakar", CLIENT_PHONE.substring(1))) {
            assertThat(Api.texts(api.get("/agent/transfer-requests?q=" + q, back.token(), 200).get("items"),
                    "reference")).as(q).containsExactly(reference);
        }
        assertThat(api.get("/agent/transfer-requests/" + reference, back.token(), 200).get("printCount").asInt())
                .isEqualTo(1);
        Api.Download copy = print(back, reference);
        assertThat(copy.contentDisposition()).contains("demande-" + reference + "-duplicata.pdf");
        assertThat(text(copy)).contains("DUPLICATA", NOTICE);

        // Encaissement : agence habilitée seulement, et pour le montant exact.
        supply(200_000);
        Map<String, Object> cash = received(request, 101_500);
        assertCode(api.post(cashIn(reference), agent.token(), cash, 403), "AGENCY_NOT_AUTHORIZED");
        grant(agent, "CASH_COLLECTION");
        JsonNode mismatch = api.post(cashIn(reference), agent.token(), received(request, 100_000), 422);
        assertCode(mismatch, "RECEIVED_AMOUNT_MISMATCH");
        assertThat(mismatch.get("expectedXaf").asLong()).isEqualTo(101_500);
        assertThat(balance(agent)).isEqualTo(200_000);
        api.post(cashIn(reference), agent.token(), cash, 200);
        JsonNode collected = api.get("/agent/transfer-requests/" + reference, agent.token(), 200);
        assertThat(collected.get("status").asString()).isEqualTo("DEPOSIT_CONFIRMED");
        assertThat(collected.get("statusLabel").asString())
                .isEqualTo("Encaissée, décaissement en attente d'autorisation");
        assertThat(collected.get("receivedXaf").asLong()).isEqualTo(101_500);
        String code = collected.get("pickupCode").asString();
        assertThat(code).matches("\\d{8}");

        // Le paiement n'est disponible qu'après l'autorisation du décaissement.
        Desk douala = agent(partner("CM", 3), 4);
        api.get("/agent/transfers/" + reference, douala.token(), 404);
        JsonNode staffView = api.get("/backoffice/transfers/" + request.get("id").asString(), operator.accessToken(), 200);
        assertThat(staffView.get("channel").asString()).isEqualTo("COUNTER");
        assertThat(staffView.get("receivedXaf").asLong()).isEqualTo(101_500);
        assertThat(staffView.get("pickupCode").isNull()).isTrue();
        assertThat(Api.texts(staffView.get("timeline"), "type")).containsExactly("CREATED", "FORM_PRINTED",
                "FORM_PRINTED", "STATUS_CHANGED");
        api.staffAction(operator, staffView, "start-processing", null, 200);
        JsonNode payout = api.get("/agent/transfers/" + reference, douala.token(), 200);
        assertThat(payout.get("cashXaf").asLong()).isEqualTo(100_000);
        api.post("/agent/transfers/" + reference + "/cash-out", douala.token(),
                Map.of("version", payout.get("version").asLong(), "pickupCode", code), 200);
        JsonNode paid = api.get("/agent/transfer-requests/" + reference, agent.token(), 200);
        assertThat(paid.get("status").asString()).isEqualTo("PAID");
        assertThat(paid.get("pickupCode").isNull()).isTrue();
        assertThat(database.count("select sum(balance_xaf) from uv_account")).isZero();
    }

    // ------------------------------------------------------------------ KYC fait une seule fois

    @Test
    void kycIsDoneOnceForEveryAgencyUntilTheIdExpires() {
        String clientId = validatedClient(agent, CLIENT_PHONE, "TD-0001");
        createRequest(agent, clientId, 10_000);
        createRequest(agent, clientId, 20_000);

        // Une autre agence retrouve le client par téléphone (même local) ou pièce exacts, jamais par son nom.
        Desk other = agent(partner, 5);
        for (String q : List.of("+23566123456", "23566123456", "66 12 34 56", "td-0001")) {
            assertThat(Api.texts(api.get("/agent/clients?q=" + q, other.token(), 200), "id")).as(q)
                    .containsExactly(clientId);
        }
        assertThat(api.get("/agent/clients?q=abakar", other.token(), 200)).isEmpty();
        assertThat(api.get("/agent/clients?q=abakar mou", agent.token(), 200)).hasSize(1);
        assertThat(api.get("/agent/clients?q=%%%", agent.token(), 200)).isEmpty();
        createRequest(other, clientId, 30_000);
        assertThat(api.get("/agent/transfer-requests?clientId=" + clientId, other.token(), 200).get("totalElements")
                .asLong()).isEqualTo(1);

        // Dossier validé : verrouillé. Pièce expirée : plus de transfert, et le dossier se met à jour au guichet.
        Map<String, Object> renewed = identity("TD-0002");
        assertCode(api.put("/agent/clients/" + clientId, agent.token(), renewed, 409), "KYC_NOT_EDITABLE");
        database.jdbc().update("update kyc_file set id_expiry_date = current_date - 1");
        assertCode(quote(agent, clientId, 10_000, 403), "KYC_EXPIRED");
        JsonNode expired = api.get("/agent/clients/" + clientId, agent.token(), 200).get("kyc");
        assertThat(expired.get("expired").asBoolean()).isTrue();
        assertThat(expired.get("canSendTransfer").asBoolean()).isFalse();
        assertThat(expired.get("editable").asBoolean()).isTrue();

        JsonNode reopened = api.put("/agent/clients/" + clientId, agent.token(), renewed, 200);
        assertThat(reopened.get("kyc").get("status").asString()).isEqualTo("DRAFT");
        assertThat(reopened.get("kyc").get("documents")).isEmpty();
        assertThat(reopened.get("kyc").get("decidedAt").isNull()).isTrue();
        JsonNode incomplete = api.post("/agent/clients/" + clientId + "/kyc-check", agent.token(), check(reopened), 422);
        assertThat(Api.texts(incomplete.get("errors"), "field")).containsExactly("documents.FRONT", "documents.BACK");
        attachAndCheck(agent, clientId);
        approve(clientId);
        createRequest(agent, clientId, 10_000);
    }

    @Test
    void anOnlineClientWithAnExpiredIdCanRenewTheFile() {
        Session client = api.validatedClient("TD", operator);
        database.jdbc().update("update kyc_file set id_expiry_date = current_date - 1");
        assertCode(api.post("/transfers/quote", client.accessToken(),
                Map.of("originCountry", "TD", "destinationCountry", "CM", "amountXaf", 1_000), 403), "KYC_EXPIRED");
        JsonNode mine = api.get("/kyc/me", client.accessToken(), 200);
        assertThat(mine.get("expired").asBoolean()).isTrue();
        assertThat(Api.values(mine.get("availableActions"))).containsExactly("EDIT");
        assertThat(api.submitKyc(client, "TD").get("status").asString()).isEqualTo("SUBMITTED");
    }

    // ------------------------------------------------------------------ habilitations et accès aux pièces

    @Test
    void onlyAuthorizedProfilesOpenIdDocumentsAndDecide() {
        String clientId = createClient(agent, CLIENT_PHONE, "TD-0001").get("id").asString();
        attachAndCheck(agent, clientId);
        JsonNode row = api.get("/backoffice/kyc-files", operator.accessToken(), 200).get("items").get(0);
        String path = "/agency/kyc-files/" + row.get("id").asString();
        JsonNode file = api.get("/backoffice/kyc-files/" + row.get("id").asString(), operator.accessToken(), 200);
        String piece = "/files/" + file.get("documents").get(0).get("fileId").asString();

        api.download(piece, operator.accessToken(), 200);
        for (Desk desk : List.of(agent, partner)) {
            api.download(piece, desk.token(), 404);
            assertCode(api.get("/agency/kyc-files", desk.token(), 403), "AGENCY_NOT_AUTHORIZED");
        }

        // Seul l'admin habilite ; un super partenaire n'encaisse pas.
        String permissions = "/admin/agencies/" + partner.id() + "/permissions";
        api.put(permissions, operator.accessToken(), Map.of("permissions", List.of("KYC_APPROVAL"), "version", 0), 403);
        api.put(permissions, admin.accessToken(), Map.of("permissions", List.of("CASH_COLLECTION"), "version", 0), 400);
        grant(partner, "KYC_APPROVAL");
        Desk rival = partner("TD", 6);
        grant(rival, "KYC_APPROVAL");

        api.get(path, rival.token(), 404);
        api.download(piece, rival.token(), 404);
        assertThat(api.get("/agency/kyc-files", rival.token(), 200).get("totalElements").asLong()).isZero();
        api.download(piece, partner.token(), 200);
        assertThat(api.get("/agency/kyc-files?status=SUBMITTED", partner.token(), 200).get("totalElements").asLong())
                .isEqualTo(1);
        assertCode(api.post(path + "/reject", partner.token(), version(row), 422), "REASON_REQUIRED");
        api.post(path + "/validate", partner.token(), version(row), 200);
        assertThat(api.get("/agent/clients/" + clientId, agent.token(), 200).get("kyc").get("decidedBy").asString())
                .isEqualTo("Responsable 1");

        // Celui qui contrôle n'approuve pas : l'agent ne peut pas être habilité.
        assertThat(Api.texts(api.put("/admin/agencies/" + agent.id() + "/permissions", admin.accessToken(),
                Map.of("permissions", List.of("KYC_APPROVAL"), "version", 0), 400).get("errors"), "field"))
                .containsExactly("permissions");

        // Habilitation retirée : plus d'accès, tout de suite.
        grant(partner);
        api.download(piece, partner.token(), 404);
        api.get(path, partner.token(), 403);
    }

    /** Garde-fou de la décision elle même, au cas où la personne qui a contrôlé obtiendrait un jour ce droit. */
    @Test
    void whoeverCheckedTheIdentityCannotDecide() {
        String clientId = createClient(agent, CLIENT_PHONE, "TD-0001").get("id").asString();
        attachAndCheck(agent, clientId);
        grant(partner, "KYC_APPROVAL");
        JsonNode row = api.get("/agency/kyc-files", partner.token(), 200).get("items").get(0);
        String path = row.get("id").asString();
        database.jdbc().update("update kyc_file set checked_by = ?::uuid", partner.session().userId());
        assertCode(api.post("/agency/kyc-files/" + path + "/validate", partner.token(), version(row), 403), "ACCESS_DENIED");
        Map<String, Object> refusal = Map.of("version", row.get("version").asLong(), "reason", "Motif");
        assertCode(api.post("/agency/kyc-files/" + path + "/reject", partner.token(), refusal, 403), "ACCESS_DENIED");
        api.post("/backoffice/kyc-files/" + path + "/validate", operator.accessToken(), version(row), 200);
    }

    @Test
    void aFileSubmittedOnlineIsNeverOpenToAnAgency() {
        grant(partner, "KYC_APPROVAL");
        Session client = api.registerClient("TD");
        String id = api.submitKyc(client, "TD").get("id").asString();
        api.get("/agency/kyc-files/" + id, partner.token(), 404);
        assertThat(api.get("/kyc/me", client.accessToken(), 200).get("counterCheck").isNull()).isTrue();
    }

    // ------------------------------------------------------------------ règles de saisie

    @Test
    void counterRulesOnClientsAndRequests() {
        String clientId = validatedClient(agent, CLIENT_PHONE, "TD-0001");
        assertCode(api.post("/agent/clients", agent.token(),
                Map.of("phone", CLIENT_PHONE, "identity", identity("X")), 409), "PHONE_ALREADY_USED");
        api.post("/agent/clients", partner.token(), Map.of("phone", "+23566000111", "identity", identity("X")), 403);

        Map<String, Object> body = cashPickup(clientId, 100_000);
        body.remove("purpose");
        JsonNode noPurpose = api.post("/agent/transfer-requests", agent.token(), body, 400);
        assertThat(Api.texts(noPurpose.get("errors"), "field")).containsExactly("purpose");
        body = cashPickup(clientId, 100_000);
        body.put("originCountry", "CM");
        assertThat(Api.texts(api.post("/agent/transfer-requests", agent.token(), body, 400).get("errors"), "field"))
                .containsExactly("originCountry");
        body = cashPickup(clientId, 100_000);
        body.put("expectedTotalXaf", 100_000);
        assertCode(api.post("/agent/transfer-requests", agent.token(), body, 409), "QUOTE_CHANGED");

        // Contrôle d'identité : l'agent doit confirmer qu'il a vu la pièce.
        JsonNode second = createClient(agent, "+23566000222", "TD-0009");
        api.post("/agent/clients/" + second.get("id").asString() + "/kyc-check", agent.token(),
                Map.of("version", second.get("version").asLong(), "identityConfirmed", false), 400);

        // Client désactivé par IFRIK : plus servi au guichet (et Keycloak n'est pas appelé, il ne le connaît pas).
        api.patch("/admin/users/" + clientId, admin.accessToken(), Map.of("enabled", false, "version", 0), 200);
        assertCode(quote(agent, clientId, 1_000, 403), "ACCESS_DENIED");
    }

    @Test
    void doubleClicksCreateOneRequestAndPrintOneOriginal() throws Exception {
        String clientId = validatedClient(agent, CLIENT_PHONE, "TD-0001");
        Map<String, Object> body = cashPickup(clientId, 100_000);
        Map<String, String> key = Map.of("Idempotency-Key", "double-clic");
        List<Integer> statuses = inParallel(
                () -> api.postRaw("/agent/transfer-requests", agent.token(), body, key).status());
        assertThat(statuses).containsOnlyOnce(201).containsOnly(200, 201);
        assertThat(database.count("select count(*) from transfer")).isEqualTo(1);

        String reference = api.get("/agent/transfer-requests", agent.token(), 200).get("items").get(0)
                .get("reference").asString();
        List<Boolean> originals = inParallel(() -> !print(agent, reference).contentDisposition().contains("duplicata"));
        assertThat(originals).containsOnlyOnce(true);

        Desk other = agent(partner, 5);
        api.get("/agent/transfer-requests/" + reference, other.token(), 404);
        api.downloadByPost("/agent/transfer-requests/" + reference + "/form", other.token(), 404);
        assertThat(api.get("/agent/transfer-requests", other.token(), 200).get("totalElements").asLong()).isZero();
    }

    /** Le code de retrait d'un client qui a un compte en ligne reste visible de lui seul. */
    @Test
    void thePickupCodeOfAnOnlineClientIsNotShownAtTheCounter() {
        Session client = api.validatedClient("TD", operator);
        JsonNode request = api.post("/agent/transfer-requests", agent.token(), cashPickup(client.userId(), 1_000), 201);
        String reference = request.get("reference").asString();
        supply(10_000);
        grant(agent, "CASH_COLLECTION");
        api.post(cashIn(reference), agent.token(), received(request, 1_015), 200);
        assertThat(api.get("/agent/transfer-requests/" + reference, agent.token(), 200).get("pickupCode").isNull())
                .isTrue();
        JsonNode mine = api.get("/transfers/" + request.get("id").asString(), client.accessToken(), 200);
        assertThat(mine.get("pickupCode").asString()).matches("\\d{8}");
        assertThat(mine.get("purpose").asString()).isEqualTo("Frais de scolarité");
        assertThat(Api.texts(mine.get("timeline"), "type")).doesNotContain("FORM_PRINTED");
    }

    // ------------------------------------------------------------------ outils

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
        return new Desk(created.get("id").asString(), api.login(email(n), Api.PASSWORD));
    }

    private Desk agent(Desk superPartner, int n) {
        JsonNode created = api.post("/super-partner/agents", superPartner.token(), newAgency(n), 201);
        assertThat(created.get("permissions")).isEmpty();
        return new Desk(created.get("id").asString(), api.login(email(n), Api.PASSWORD));
    }

    private void grant(Desk desk, String... permissions) {
        long version = api.get("/backoffice/agencies/" + desk.id(), operator.accessToken(), 200).get("version").asLong();
        JsonNode view = api.put("/admin/agencies/" + desk.id() + "/permissions", admin.accessToken(),
                Map.of("permissions", List.of(permissions), "version", version), 200);
        assertThat(Api.values(view.get("permissions"))).containsExactly(permissions);
        assertThat(view.get("version").asLong()).isGreaterThan(version);
    }

    private void supply(long amount) {
        api.post("/backoffice/super-partners/" + partner.id() + "/uv-issues", operator.accessToken(),
                Map.of("amountXaf", amount, "paymentReference", "V"), Map.of("Idempotency-Key", "vente"), 200);
        api.post("/super-partner/uv-supplies", partner.token(), Map.of("agentId", agent.id(), "amountXaf", amount),
                Map.of("Idempotency-Key", "envoi"), 200);
    }

    private long balance(Desk desk) {
        return api.get("/agency/me", desk.token(), 200).get("uvBalanceXaf").asLong();
    }

    private static Map<String, Object> identity(String idNumber) {
        Map<String, Object> identity = new LinkedHashMap<>();
        identity.put("lastName", "Abakar");
        identity.put("firstNames", "Moussa");
        identity.put("birthDate", "1990-05-20");
        identity.put("nationality", "TD");
        identity.put("residenceCountry", "TD");
        identity.put("idNumber", idNumber);
        identity.put("idExpiryDate", LocalDate.now().plusYears(5).toString());
        identity.put("acceptedConsents", List.of(Map.of("code", "DATA_PROCESSING", "textVersion", "demo-1"),
                Map.of("code", "TERMS_OF_SERVICE", "textVersion", "demo-1")));
        return identity;
    }

    private JsonNode createClient(Desk desk, String phone, String idNumber) {
        return api.post("/agent/clients", desk.token(), Map.of("phone", phone, "identity", identity(idNumber)), 201);
    }

    private JsonNode attachAndCheck(Desk desk, String clientId) {
        String path = "/agent/clients/" + clientId;
        api.upload(path + "/documents", desk.token(), Map.of("side", "FRONT"), Api.specimen("cni-recto.png"),
                "recto.png", Map.of(), 201);
        JsonNode card = api.upload(path + "/documents", desk.token(), Map.of("side", "BACK"),
                Api.specimen("cni-verso.png"), "verso.png", Map.of(), 201);
        assertThat(Api.texts(card.get("kyc").get("documents"), "side")).containsExactly("FRONT", "BACK");
        return api.post(path + "/kyc-check", desk.token(), check(card), 200);
    }

    private static Map<String, Object> check(JsonNode card) {
        return Map.of("version", card.get("version").asLong(), "identityConfirmed", true, "note", "Pièce originale vue.");
    }

    private void approve(String clientId) {
        for (JsonNode row : api.get("/backoffice/kyc-files?status=SUBMITTED", operator.accessToken(), 200).get("items")) {
            if (row.get("userId").asString().equals(clientId)) {
                api.post("/backoffice/kyc-files/" + row.get("id").asString() + "/validate", operator.accessToken(),
                        version(row), 200);
            }
        }
    }

    private String validatedClient(Desk desk, String phone, String idNumber) {
        String clientId = createClient(desk, phone, idNumber).get("id").asString();
        attachAndCheck(desk, clientId);
        approve(clientId);
        return clientId;
    }

    private JsonNode quote(Desk desk, String clientId, long amount, int status) {
        return api.post("/agent/transfer-requests/quote", desk.token(), Map.of("clientId", clientId, "originCountry",
                "TD", "destinationCountry", "CM", "amountXaf", amount), status);
    }

    private Map<String, Object> cashPickup(String clientId, long amount) {
        UUID point = UUID.randomUUID();
        database.jdbc().update("insert into payout_point (id, country, name, city, address, active) "
                + "values (?, 'CM', 'Agence Akwa', 'Douala', 'Rue 1', true)", point);
        Map<String, Object> body = api.transferRequest("TD", "CM", amount, amount + amount * 150 / 10_000);
        body.put("clientId", clientId);
        body.put("purpose", "Frais de scolarité");
        @SuppressWarnings("unchecked")
        Map<String, Object> beneficiary = (Map<String, Object>) body.get("beneficiary");
        beneficiary.put("payoutMethod", "CASH_PICKUP");
        beneficiary.put("payoutDetails", Map.of("payoutPointId", point.toString()));
        return body;
    }

    private void createRequest(Desk desk, String clientId, long amount) {
        api.post("/agent/transfer-requests", desk.token(), cashPickup(clientId, amount), 201);
    }

    private Api.Download print(Desk desk, String reference) {
        return api.downloadByPost("/agent/transfer-requests/" + reference + "/form", desk.token(), 200);
    }

    private static String text(Api.Download pdf) throws IOException {
        assertThat(pdf.contentType()).isEqualTo("application/pdf");
        try (PDDocument document = Loader.loadPDF(pdf.content())) {
            assertThat(document.getNumberOfPages()).isEqualTo(1);
            assertThat(document.getPage(0).getMediaBox().getWidth()).isEqualTo(PDRectangle.A4.getWidth());
            assertThat(document.getPage(0).getMediaBox().getHeight()).isEqualTo(PDRectangle.A4.getHeight());
            return new PDFTextStripper().getText(document);
        }
    }

    private static String cashIn(String reference) {
        return "/agent/transfers/" + reference + "/cash-in";
    }

    private static Map<String, Object> received(JsonNode request, long amount) {
        return Map.of("version", request.get("version").asLong(), "receivedXaf", amount);
    }

    private static Map<String, Object> version(JsonNode n) {
        return Map.of("version", n.get("version").asLong());
    }

    private static void assertCode(JsonNode error, String code) {
        assertThat(error.get("code").asString()).isEqualTo(code);
    }

    private static <T> List<T> inParallel(Callable<T> call) throws Exception {
        try (ExecutorService pool = Executors.newFixedThreadPool(6)) {
            List<T> results = new ArrayList<>();
            for (var future : pool.invokeAll(Collections.nCopies(6, call))) {
                results.add(future.get());
            }
            return results;
        }
    }
}
