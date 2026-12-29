package com.ifrik;

import static org.assertj.core.api.Assertions.assertThat;

import com.ifrik.collection.CollectionAdmin;
import com.ifrik.collection.CollectionCatalog;
import com.ifrik.collection.CorridorView;
import com.ifrik.shared.BusinessTime;
import com.ifrik.shared.Role;
import com.ifrik.support.Api;
import com.ifrik.support.Api.Session;
import com.ifrik.support.IntegrationTest;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

/** Transferts de bout en bout (ADR 0002 : AC-7 à AC-15, AC-17 ; scénarios S1 et S4). */
class TransferApiTest extends IntegrationTest {

    @Autowired
    CollectionCatalog catalog;

    @Autowired
    CollectionAdmin collectionAdmin;

    Session operator;

    @BeforeEach
    void setUp() {
        operator = api.staff(Role.OPERATOR);
    }

    @Test
    void scenarioS1FromCreationToReceipt() {
        Session client = api.validatedClient("TD", operator);
        JsonNode transfer = api.createTransfer(client, "TD", "CM", 250_000);
        assertThat(transfer.get("reference").asString()).isEqualTo("IFK-0001");
        assertThat(transfer.get("status").asString()).isEqualTo("PENDING_DEPOSIT");
        assertThat(transfer.get("feeXaf").asLong()).isEqualTo(3_750);
        assertThat(transfer.get("totalXaf").asLong()).isEqualTo(253_750);
        assertThat(transfer.get("beneficiary").get("phone").asString()).isEqualTo("+237690009999");
        String id = transfer.get("id").asString();

        JsonNode instructions = api.get("/transfers/" + id + "/deposit-instructions", client.accessToken(), 200);
        assertThat(instructions.get("deposit").get("country").asString()).isEqualTo("TD");
        assertThat(instructions.get("deposit").get("demoNotice").asString()).contains("DÉMONSTRATION");
        assertThat(api.get("/transfers/" + id + "/receipt", client.accessToken(), 409).get("code").asString())
                .isEqualTo("RECEIPT_NOT_AVAILABLE");

        transfer = api.submitProof(client, transfer, 201);
        assertThat(transfer.get("status").asString()).isEqualTo("PROOF_SUBMITTED");

        JsonNode queue = api.get("/backoffice/transfers?status=PROOF_SUBMITTED", operator.accessToken(), 200);
        assertThat(Api.texts(queue.get("items"), "reference")).containsExactly("IFK-0001");
        api.post("/backoffice/transfers/" + id + "/comments", operator.accessToken(),
                Map.of("text", "Montant conforme au bordereau."), 201);

        JsonNode staffView = api.get("/backoffice/transfers/" + id, operator.accessToken(), 200);
        staffView = api.staffAction(operator, staffView, "confirm-deposit", null, 200);
        staffView = api.staffAction(operator, staffView, "start-processing", null, 200);
        staffView = api.staffAction(operator, staffView, "mark-paid", null, 200);
        assertThat(staffView.get("status").asString()).isEqualTo("PAID");
        assertThat(staffView.get("paidAt").isNull()).isFalse();

        JsonNode mine = api.get("/transfers/" + id, client.accessToken(), 200);
        assertThat(Api.texts(mine.get("timeline"), "type"))
                .containsExactly("CREATED", "PROOF_SUBMITTED", "PROOF_ACCEPTED", "STATUS_CHANGED", "STATUS_CHANGED");
        assertThat(Api.texts(mine.get("timeline"), "actor")).containsOnly("YOU", "IFRIK");
        assertThat(Api.texts(staffView.get("timeline"), "type")).contains("NOTE");

        JsonNode receipt = api.get("/transfers/" + id + "/receipt", client.accessToken(), 200);
        assertThat(receipt.get("fictitious").asBoolean()).isTrue();
        assertThat(receipt.get("totalXaf").asLong()).isEqualTo(253_750);
        assertThat(receipt.get("depositConfirmedAt").isNull()).isFalse();

        database.awaitEventsProcessed();
        JsonNode notifications = api.get("/notifications", client.accessToken(), 200);
        assertThat(Api.texts(notifications.get("items"), "type")).containsExactlyInAnyOrder(
                "KYC_VALIDATED", "DEPOSIT_CONFIRMED", "TRANSFER_PROCESSING", "TRANSFER_PAID");
        assertThat(api.get("/notifications/unread-count", client.accessToken(), 200).get("count").asLong())
                .isEqualTo(4);
        api.post("/notifications/read-all", client.accessToken(), null, 200);
        assertThat(api.get("/notifications/unread-count", client.accessToken(), 200).get("count").asLong()).isZero();
    }

    @Test
    void scenarioS4RefusedProofThenNewProof() {
        Session client = api.validatedClient("CM", operator);
        JsonNode transfer = api.createTransfer(client, "CM", "TD", 1_000_000);
        transfer = api.submitProof(client, transfer, 201);
        JsonNode refused = api.staffAction(operator, transfer, "reject-deposit", null, 422);
        assertThat(refused.get("code").asString()).isEqualTo("REASON_REQUIRED");
        transfer = api.staffAction(operator, transfer, "reject-deposit", "Montant illisible.", 200);

        JsonNode mine = api.get("/transfers/" + transfer.get("id").asString(), client.accessToken(), 200);
        assertThat(mine.get("status").asString()).isEqualTo("DEPOSIT_TO_COMPLETE");
        assertThat(mine.get("statusReason").asString()).isEqualTo("Montant illisible.");

        mine = api.submitProof(client, mine, 201);
        assertThat(mine.get("status").asString()).isEqualTo("PROOF_SUBMITTED");
        JsonNode proofs = api.get("/transfers/" + mine.get("id").asString() + "/deposit-proofs",
                client.accessToken(), 200);
        assertThat(Api.texts(proofs, "status")).containsExactly("REFUSED", "SUBMITTED");
        assertThat(proofs.get(0).get("refusalReason").asString()).isEqualTo("Montant illisible.");
    }

    @Test
    void creationIsRefusedWhenRulesAreBroken() {
        Session notValidated = api.registerClient("TD");
        assertThat(api.post("/transfers/quote", notValidated.accessToken(),
                Map.of("originCountry", "TD", "destinationCountry", "CM", "amountXaf", 1000), 403)
                .get("code").asString()).isEqualTo("KYC_NOT_VALIDATED");

        Session client = api.validatedClient("TD", operator);
        String token = client.accessToken();
        assertThat(api.post("/transfers", token, api.transferRequest("TD", "TD", 1000, 1015), 422)
                .get("code").asString()).isEqualTo("SAME_COUNTRY");
        assertThat(api.post("/transfers", token, api.transferRequest("TD", "CM", 0, 0), 422)
                .get("code").asString()).isEqualTo("AMOUNT_OUT_OF_RANGE");
        assertThat(api.post("/transfers", token, api.transferRequest("TD", "CM", 50_000_001, 50_750_001), 422)
                .get("code").asString()).isEqualTo("AMOUNT_OUT_OF_RANGE");

        Map<String, Object> wrongPrefix = api.transferRequest("TD", "CM", 1000, 1015);
        @SuppressWarnings("unchecked")
        Map<String, Object> beneficiary = (Map<String, Object>) wrongPrefix.get("beneficiary");
        beneficiary.put("phone", "+23566001122");
        assertThat(Api.texts(api.post("/transfers", token, wrongPrefix, 400).get("errors"), "field"))
                .containsExactly("beneficiary.phone");

        Map<String, Object> missingDetails = api.transferRequest("TD", "CM", 1000, 1015);
        @SuppressWarnings("unchecked")
        Map<String, Object> b2 = (Map<String, Object>) missingDetails.get("beneficiary");
        b2.put("payoutDetails", Map.of("bankName", "Banque"));
        assertThat(api.post("/transfers", token, missingDetails, 400).get("code").asString())
                .isEqualTo("VALIDATION_ERROR");

        CorridorView corridor = catalog.corridors().stream()
                .filter(c -> c.originCountry().equals("TD") && c.destinationCountry().equals("CM")).findFirst()
                .orElseThrow();
        collectionAdmin.updateCorridor(corridor.id(), null, false, corridor.version());
        assertThat(api.post("/transfers", token, api.transferRequest("TD", "CM", 1000, 1015), 422)
                .get("code").asString()).isEqualTo("CORRIDOR_NOT_AVAILABLE");
        assertThat(database.count("select count(*) from transfer")).isZero();
    }

    @Test
    void comingSoonPayoutMethodIsListedButRefused() {
        Session client = api.validatedClient("TD", operator);
        com.ifrik.collection.PayoutMethodView bank = collectionAdmin.payoutOptions().stream()
                .filter(o -> o.country().equals("CM") && o.method() == com.ifrik.collection.PayoutMethod.BANK_TRANSFER)
                .findFirst().orElseThrow();
        collectionAdmin.updatePayoutOption(bank.id(), com.ifrik.collection.Availability.COMING_SOON, null,
                bank.version());

        CorridorView corridor = catalog.corridors().stream()
                .filter(c -> c.originCountry().equals("TD") && c.destinationCountry().equals("CM")).findFirst()
                .orElseThrow();
        JsonNode methods = api.get("/corridors/" + corridor.id() + "/payout-methods", client.accessToken(), 200);
        assertThat(Api.texts(methods, "availability")).contains("COMING_SOON");
        assertThat(api.post("/transfers", client.accessToken(), api.transferRequest("TD", "CM", 1000, 1015), 422)
                .get("code").asString()).isEqualTo("PAYOUT_METHOD_NOT_AVAILABLE");
    }

    @Test
    void quoteChangedBetweenSimulationAndConfirmation() {
        Session client = api.validatedClient("TD", operator);
        JsonNode quote = api.post("/transfers/quote", client.accessToken(),
                Map.of("originCountry", "TD", "destinationCountry", "CM", "amountXaf", 100_000), 200);
        CorridorView corridor = catalog.corridors().stream()
                .filter(c -> c.originCountry().equals("TD") && c.destinationCountry().equals("CM")).findFirst()
                .orElseThrow();
        collectionAdmin.updateCorridor(corridor.id(), 200, null, corridor.version());

        JsonNode problem = api.post("/transfers", client.accessToken(),
                api.transferRequest("TD", "CM", 100_000, quote.get("totalXaf").asLong()), 409);
        assertThat(problem.get("code").asString()).isEqualTo("QUOTE_CHANGED");
        assertThat(problem.get("quote").get("totalXaf").asLong()).isEqualTo(102_000);
    }

    @Test
    void idempotencyKeyReturnsTheSameTransferEvenUnderConcurrency() throws Exception {
        Session client = api.validatedClient("TD", operator);
        Map<String, Object> request = api.transferRequest("TD", "CM", 10_000, 10_150);
        String key = UUID.randomUUID().toString();

        int threads = 4;
        CountDownLatch start = new CountDownLatch(1);
        List<Future<String>> results = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            for (int i = 0; i < threads; i++) {
                results.add(pool.submit(() -> {
                    start.await();
                    return createWithKey(client, request, key);
                }));
            }
            start.countDown();
            List<String> ids = new ArrayList<>();
            for (Future<String> r : results) {
                ids.add(r.get());
            }
            assertThat(ids).hasSize(threads).containsOnly(ids.getFirst());
        }
        assertThat(database.count("select count(*) from transfer")).isEqualTo(1);

        Map<String, Object> different = api.transferRequest("TD", "CM", 20_000, 20_300);
        assertThat(api.post("/transfers", client.accessToken(), different, Map.of("Idempotency-Key", key), 422)
                .get("code").asString()).isEqualTo("IDEMPOTENCY_KEY_REUSED");
    }

    /** Une seule requête aboutit en 201 ; les autres, rejouées, répondent 200 avec le même transfert. */
    private String createWithKey(Session client, Map<String, Object> request, String key) {
        Api.Response response = api.postRaw("/transfers", client.accessToken(), request, Map.of("Idempotency-Key", key));
        assertThat(response.status()).as("%s", response.body()).isIn(200, 201);
        return response.body().get("id").asString();
    }

    @Test
    void operatorCancellationAfterConfirmedFundsFlagsARefundAndNotifiesOnce() {
        Session client = api.validatedClient("TD", operator);
        JsonNode transfer = api.createTransfer(client, "TD", "CM", 500_000);
        transfer = api.submitProof(client, transfer, 201);
        transfer = api.staffAction(operator, transfer, "confirm-deposit", null, 200);
        JsonNode cancelled = api.staffAction(operator, transfer, "cancel", "Demande du client par téléphone.", 200);
        assertThat(cancelled.get("status").asString()).isEqualTo("CANCELLED");
        assertThat(cancelled.get("refundRequired").asBoolean()).isTrue();
        assertThat(cancelled.get("refundNotice").asString()).contains("Remboursement à prévoir");

        database.awaitEventsProcessed();
        assertThat(database.count("select count(*) from notification where recipient_user_id = ?::uuid "
                + "and type = 'TRANSFER_CANCELLED'", client.userId())).isEqualTo(1);
    }

    @Test
    void rejectionRefusesThePendingProofWithoutAnExtraNotification() {
        Session client = api.validatedClient("CM", operator);
        JsonNode transfer = api.createTransfer(client, "CM", "TD", 300_000);
        transfer = api.submitProof(client, transfer, 201);
        JsonNode rejected = api.staffAction(operator, transfer, "reject", "Fonds d'origine douteuse.", 200);
        assertThat(rejected.get("status").asString()).isEqualTo("REJECTED");
        assertThat(rejected.get("refundRequired").asBoolean()).isFalse();
        assertThat(rejected.get("depositProofs").get(0).get("status").asString()).isEqualTo("REFUSED");

        database.awaitEventsProcessed();
        assertThat(database.jdbc().queryForList(
                "select type from notification where recipient_user_id = ?::uuid order by created_at", String.class,
                client.userId())).containsExactly("KYC_VALIDATED", "TRANSFER_REJECTED");
        assertThat(api.staffAction(operator, rejected, "cancel", "Trop tard.", 409).get("code").asString())
                .isEqualTo("INVALID_STATUS_TRANSITION");
    }

    @Test
    void clientCancelsOnlyBeforeAnyProof() {
        Session client = api.validatedClient("TD", operator);
        JsonNode first = api.createTransfer(client, "TD", "CM", 10_000);
        JsonNode cancelled = api.post("/transfers/" + first.get("id").asString() + "/cancel", client.accessToken(),
                Map.of("version", first.get("version").asLong()), 200);
        assertThat(cancelled.get("status").asString()).isEqualTo("CANCELLED");

        JsonNode second = api.submitProof(client, api.createTransfer(client, "TD", "CM", 10_000), 201);
        assertThat(api.post("/transfers/" + second.get("id").asString() + "/cancel", client.accessToken(),
                Map.of("version", second.get("version").asLong()), 409).get("code").asString())
                .isEqualTo("INVALID_STATUS_TRANSITION");

        database.awaitEventsProcessed();
        assertThat(database.count("select count(*) from notification where type = 'TRANSFER_CANCELLED'")).isZero();
    }

    @Test
    void concurrentOperatorDecisionsConflict() {
        Session other = api.staff(Role.OPERATOR);
        Session client = api.validatedClient("TD", operator);
        JsonNode transfer = api.submitProof(client, api.createTransfer(client, "TD", "CM", 10_000), 201);
        api.staffAction(operator, transfer, "confirm-deposit", null, 200);
        assertThat(api.staffAction(other, transfer, "reject-deposit", "Refus.", 409).get("code").asString())
                .isEqualTo("VERSION_CONFLICT");
    }

    @Test
    void proofRulesAreChecked() {
        Session client = api.validatedClient("CM", operator);
        JsonNode transfer = api.createTransfer(client, "CM", "TD", 10_000);
        String path = "/transfers/" + transfer.get("id").asString() + "/deposit-proofs";
        String version = transfer.get("version").asString();

        JsonNode future = api.upload(path, client.accessToken(), Map.of("version", version, "depositDate",
                LocalDate.now(BusinessTime.ZONE).plusDays(2).toString()), Api.specimen("bordereau-depot.png"), "b.png",
                Map.of(), 400);
        assertThat(Api.texts(future.get("errors"), "field")).containsExactly("depositDate");
        api.upload(path, client.accessToken(), Map.of("version", version, "depositDate",
                        LocalDate.now(BusinessTime.ZONE).toString()), "texte simple, pas un justificatif".getBytes(),
                "faux.pdf", Map.of(), 415);
        assertThat(database.count("select count(*) from stored_file where purpose = 'DEPOSIT_PROOF'")).isZero();

        String key = UUID.randomUUID().toString();
        Map<String, String> params = Map.of("version", version, "depositDate",
                LocalDate.now(BusinessTime.ZONE).toString());
        api.upload(path, client.accessToken(), params, Api.specimen("bordereau-depot.png"), "b.png",
                Map.of("Idempotency-Key", key), 201);
        JsonNode replay = api.upload(path, client.accessToken(), params, Api.specimen("bordereau-depot.png"), "b.png",
                Map.of("Idempotency-Key", key), 200);
        assertThat(replay.get("depositProofs")).hasSize(1);
    }

    @Test
    void clientsOnlySeeTheirOwnTransfers() {
        Session owner = api.validatedClient("TD", operator);
        Session stranger = api.validatedClient("CM", operator);
        JsonNode transfer = api.createTransfer(owner, "TD", "CM", 10_000);
        String id = transfer.get("id").asString();
        assertThat(api.get("/transfers/" + id, stranger.accessToken(), 404).get("code").asString())
                .isEqualTo("RESOURCE_NOT_FOUND");
        api.get("/transfers/" + id + "/deposit-instructions", stranger.accessToken(), 404);
        assertThat(api.get("/transfers", stranger.accessToken(), 200).get("totalElements").asLong()).isZero();
        assertThat(api.get("/transfers", owner.accessToken(), 200).get("totalElements").asLong()).isEqualTo(1);
    }
}
