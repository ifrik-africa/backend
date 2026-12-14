package com.ifrik;

import static org.assertj.core.api.Assertions.assertThat;

import com.ifrik.shared.Role;
import com.ifrik.support.Api;
import com.ifrik.support.Api.Session;
import com.ifrik.support.IntegrationTest;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** Dossier KYC (ADR 0002 : AC-1 à AC-6, AC-13, AC-15). */
class KycApiTest extends IntegrationTest {

    @Test
    void noFileUntilTheClientSavesADraft() {
        Session client = api.registerClient("TD");
        JsonNode empty = api.get("/kyc/me", client.accessToken(), 200);
        assertThat(empty.get("status").asString()).isEqualTo("NOT_SUBMITTED");
        assertThat(database.count("select count(*) from kyc_file")).isZero();

        JsonNode draft = api.put("/kyc/me", client.accessToken(), Map.of("lastName", "Seulement le nom"), 200);
        assertThat(draft.get("status").asString()).isEqualTo("DRAFT");
        assertThat(draft.get("editable").asBoolean()).isTrue();
    }

    @Test
    void incompleteSubmissionListsWhatIsMissing() {
        Session client = api.registerClient("TD");
        JsonNode draft = api.put("/kyc/me", client.accessToken(), Map.of("lastName", "Test"), 200);
        JsonNode problem = api.post("/kyc/me/submit", client.accessToken(),
                Map.of("version", draft.get("version").asLong()), 422);
        assertThat(problem.get("code").asString()).isEqualTo("KYC_INCOMPLETE");
        assertThat(Api.texts(problem.get("errors"), "field"))
                .contains("firstNames", "birthDate", "documents.FRONT", "documents.BACK");
    }

    @Test
    void expiredIdOrUnderageClientCannotSubmit() {
        Session client = api.registerClient("TD");
        Map<String, Object> draft = api.completeDraft("TD", client.phone(), client.email());
        draft.put("birthDate", java.time.LocalDate.now().minusYears(17).toString());
        draft.put("idExpiryDate", java.time.LocalDate.now().minusDays(1).toString());
        api.put("/kyc/me", client.accessToken(), draft, 200);
        api.upload("/kyc/me/documents", client.accessToken(), Map.of("side", "FRONT"), Api.specimen("cni-recto.png"),
                "recto.png", Map.of(), 201);
        JsonNode file = api.upload("/kyc/me/documents", client.accessToken(), Map.of("side", "BACK"),
                Api.specimen("cni-verso.png"), "verso.png", Map.of(), 201);
        JsonNode problem = api.post("/kyc/me/submit", client.accessToken(),
                Map.of("version", file.get("version").asLong()), 422);
        assertThat(Api.texts(problem.get("errors"), "code")).containsExactlyInAnyOrder("UNDERAGE", "EXPIRED");
        assertThat(Api.texts(problem.get("errors"), "field")).containsExactlyInAnyOrder("birthDate", "idExpiryDate");
    }

    @Test
    void uploadingASideAgainReplacesIt() {
        Session client = api.registerClient("CM");
        api.put("/kyc/me", client.accessToken(), api.completeDraft("CM", client.phone(), client.email()), 200);
        api.upload("/kyc/me/documents", client.accessToken(), Map.of("side", "FRONT"), Api.specimen("cni-recto.png"),
                "a.png", Map.of(), 201);
        JsonNode file = api.upload("/kyc/me/documents", client.accessToken(), Map.of("side", "FRONT"),
                Api.specimen("cni-verso.png"), "b.png", Map.of(), 201);
        assertThat(file.get("documents")).hasSize(1);
        assertThat(file.get("documents").get(0).get("originalName").asString()).isEqualTo("b.png");

        JsonNode notAnImage = api.upload("/kyc/me/documents", client.accessToken(), Map.of("side", "BACK"),
                "ceci n'est pas une image".getBytes(), "texte.png", Map.of(), 415);
        assertThat(notAnImage.get("code").asString()).isEqualTo("UNSUPPORTED_FILE_TYPE");
    }

    @Test
    void complementRequestedThenResubmittedThenValidated() {
        Session operator = api.staff(Role.OPERATOR);
        Session client = api.registerClient("TD");
        JsonNode submitted = api.submitKyc(client, "TD");
        assertThat(submitted.get("status").asString()).isEqualTo("SUBMITTED");
        assertThat(submitted.get("editable").asBoolean()).isFalse();
        JsonNode locked = api.put("/kyc/me", client.accessToken(), Map.of("lastName", "Modifié"), 409);
        assertThat(locked.get("code").asString()).isEqualTo("KYC_NOT_EDITABLE");

        String id = submitted.get("id").asString();
        JsonNode noReason = api.post("/backoffice/kyc-files/" + id + "/request-complement", operator.accessToken(),
                Map.of("version", submitted.get("version").asLong()), 422);
        assertThat(noReason.get("code").asString()).isEqualTo("REASON_REQUIRED");
        api.post("/backoffice/kyc-files/" + id + "/request-complement", operator.accessToken(),
                Map.of("version", submitted.get("version").asLong(), "reason", "Le verso est flou."), 200);

        JsonNode mine = api.get("/kyc/me", client.accessToken(), 200);
        assertThat(mine.get("status").asString()).isEqualTo("COMPLEMENT_REQUESTED");
        assertThat(mine.get("statusReason").asString()).isEqualTo("Le verso est flou.");
        JsonNode lastEntry = mine.get("history").get(mine.get("history").size() - 1);
        assertThat(lastEntry.get("actor").asString()).isEqualTo("IFRIK");
        assertThat(lastEntry.get("actorUserId").isNull()).isTrue();

        JsonNode replaced = api.upload("/kyc/me/documents", client.accessToken(), Map.of("side", "BACK"),
                Api.specimen("cni-verso.png"), "verso-net.png", Map.of(), 201);
        JsonNode resubmitted = api.post("/kyc/me/submit", client.accessToken(),
                Map.of("version", replaced.get("version").asLong()), 200);
        JsonNode validated = api.post("/backoffice/kyc-files/" + id + "/validate", operator.accessToken(),
                Map.of("version", resubmitted.get("version").asLong()), 200);
        assertThat(validated.get("status").asString()).isEqualTo("VALIDATED");
        assertThat(api.get("/me", client.accessToken(), 200).get("kycStatus").asString()).isEqualTo("VALIDATED");

        database.awaitEventsProcessed();
        assertThat(database.count("select count(*) from notification where recipient_user_id = ?::uuid",
                client.userId())).isEqualTo(2);
    }

    @Test
    void rejectionIsFinalAndConcurrentDecisionsConflict() {
        Session operator = api.staff(Role.OPERATOR);
        Session other = api.staff(Role.OPERATOR);
        Session client = api.registerClient("CM");
        JsonNode submitted = api.submitKyc(client, "CM");
        String id = submitted.get("id").asString();
        long version = submitted.get("version").asLong();

        api.post("/backoffice/kyc-files/" + id + "/reject", operator.accessToken(),
                Map.of("version", version, "reason", "Pièce non conforme."), 200);
        JsonNode late = api.post("/backoffice/kyc-files/" + id + "/validate", other.accessToken(),
                Map.of("version", version), 409);
        assertThat(late.get("code").asString()).isEqualTo("VERSION_CONFLICT");

        JsonNode file = api.get("/kyc/me", client.accessToken(), 200);
        assertThat(file.get("status").asString()).isEqualTo("REJECTED");
        assertThat(file.get("availableActions")).isEmpty();
        api.put("/kyc/me", client.accessToken(), Map.of("lastName", "Encore"), 409);
    }

    @Test
    void staffQueueListsOldestSubmittedFirst() {
        Session operator = api.staff(Role.OPERATOR);
        Session first = api.registerClient("TD");
        api.submitKyc(first, "TD");
        Session second = api.registerClient("CM");
        api.submitKyc(second, "CM");

        JsonNode page = api.get("/backoffice/kyc-files?status=SUBMITTED", operator.accessToken(), 200);
        assertThat(page.get("totalElements").asLong()).isEqualTo(2);
        JsonNode dashboard = api.get("/backoffice/dashboard", operator.accessToken(), 200);
        assertThat(dashboard.get("kycToReview").get("count").asLong()).isEqualTo(2);
        assertThat(dashboard.get("kycToReview").get("oldest").get(0).get("userId").asString())
                .isEqualTo(first.userId());
    }
}
