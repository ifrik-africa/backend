package com.ifrik.support;

import static org.assertj.core.api.Assertions.assertThat;

import com.ifrik.identity.NewUser;
import com.ifrik.identity.UserDirectory;
import com.ifrik.identity.internal.TestIdentityProvider;
import com.ifrik.shared.BusinessTime;
import com.ifrik.shared.Role;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.stereotype.Component;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.AbstractMockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Appels HTTP de test : chaque appel vérifie le code attendu et renvoie le corps JSON. */
@Component
public class Api {

    public static final String PASSWORD = "Mot-de-passe-test-1";
    private static final AtomicInteger SEQUENCE = new AtomicInteger();

    private final MockMvc mvc;
    private final UserDirectory users;
    private final TestIdentityProvider provider;
    private final JsonMapper json = JsonMapper.builder().build();

    Api(MockMvc mvc, UserDirectory users, TestIdentityProvider provider) {
        this.mvc = mvc;
        this.users = users;
        this.provider = provider;
    }

    // ------------------------------------------------------------------ appels

    public JsonNode get(String path, String token, int expectedStatus) {
        return perform(MockMvcRequestBuilders.get("/api/v1" + path), token, expectedStatus);
    }

    public JsonNode post(String path, String token, Object body, int expectedStatus) {
        return post(path, token, body, Map.of(), expectedStatus);
    }

    public JsonNode post(String path, String token, Object body, Map<String, String> headers, int expectedStatus) {
        MockHttpServletRequestBuilder request = MockMvcRequestBuilders.post("/api/v1" + path).contentType(MediaType.APPLICATION_JSON)
                .content(body == null ? "{}" : json.writeValueAsString(body));
        headers.forEach(request::header);
        return perform(request, token, expectedStatus);
    }

    public JsonNode put(String path, String token, Object body, int expectedStatus) {
        return perform(MockMvcRequestBuilders.put("/api/v1" + path).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)), token, expectedStatus);
    }

    public JsonNode patch(String path, String token, Object body, int expectedStatus) {
        return perform(MockMvcRequestBuilders.patch("/api/v1" + path)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)), token, expectedStatus);
    }

    public JsonNode upload(String path, String token, Map<String, String> params, byte[] file, String fileName,
            Map<String, String> headers, int expectedStatus) {
        MockMultipartHttpServletRequestBuilder request = MockMvcRequestBuilders.multipart("/api/v1" + path);
        if (file != null) {
            request.file(new MockMultipartFile("file", fileName, MediaType.APPLICATION_OCTET_STREAM_VALUE, file));
        }
        params.forEach(request::param);
        headers.forEach(request::header);
        return perform(request, token, expectedStatus);
    }

    /** Téléchargement binaire : renvoie le contenu, les en-têtes sont vérifiés par l'appelant. */
    public record Download(byte[] content, String contentType, String contentDisposition) {
    }

    public Download download(String path, String token, int expectedStatus) {
        return download(MockMvcRequestBuilders.get("/api/v1" + path), token, expectedStatus);
    }

    /** Document produit par une action tracée, comme l'impression d'une demande. */
    public Download downloadByPost(String path, String token, int expectedStatus) {
        return download(MockMvcRequestBuilders.post("/api/v1" + path).accept(MediaType.APPLICATION_PDF), token,
                expectedStatus);
    }

    private Download download(AbstractMockHttpServletRequestBuilder<?> request, String token, int expectedStatus) {
        if (token != null) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        try {
            MvcResult result = mvc.perform(request).andReturn();
            assertThat(result.getResponse().getStatus()).isEqualTo(expectedStatus);
            return new Download(result.getResponse().getContentAsByteArray(), result.getResponse().getContentType(),
                    result.getResponse().getHeader(HttpHeaders.CONTENT_DISPOSITION));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** Réponse brute, sans vérification du code (pour les tests de concurrence). */
    public record Response(int status, JsonNode body) {
    }

    public Response postRaw(String path, String token, Object body, Map<String, String> headers) {
        MockHttpServletRequestBuilder request = MockMvcRequestBuilders.post("/api/v1" + path).contentType(MediaType.APPLICATION_JSON)
                .content(body == null ? "{}" : json.writeValueAsString(body));
        headers.forEach(request::header);
        return execute(request, token);
    }

    private JsonNode perform(AbstractMockHttpServletRequestBuilder<?> request, String token, int expectedStatus) {
        Response response = execute(request, token);
        assertThat(response.status()).as("%s", response.body()).isEqualTo(expectedStatus);
        return response.body();
    }

    private Response execute(AbstractMockHttpServletRequestBuilder<?> request, String token) {
        if (token != null) {
            request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        try {
            MvcResult result = mvc.perform(request).andReturn();
            String body = result.getResponse().getContentAsString();
            return new Response(result.getResponse().getStatus(),
                    body.isBlank() ? json.nullNode() : json.readTree(body));
        } catch (Exception e) {
            if (e instanceof RuntimeException re) {
                throw re;
            }
            throw new IllegalStateException(e);
        }
    }

    // ------------------------------------------------------------------ comptes

    public record Session(String userId, String accessToken, String email, String phone) {
    }

    /** Inscrit un nouveau client (e-mail et téléphone uniques) et renvoie sa session. */
    public Session registerClient(String country) {
        int n = SEQUENCE.incrementAndGet();
        String email = "client" + n + "@test.ifrik.test";
        String phone = ("TD".equals(country) ? "+235660" : "+2376900") + "%05d".formatted(n);
        post("/auth/register", null, Map.of("firstNames", "Client", "lastName", "Test" + n,
                "phone", phone, "email", email, "password", PASSWORD), 201);
        Session session = login(email, PASSWORD);
        return new Session(session.userId(), session.accessToken(), email, phone);
    }

    /** Crée un opérateur ou un admin par l'API publique du module identity, puis le connecte. */
    public Session staff(Role role) {
        int n = SEQUENCE.incrementAndGet();
        String email = role.name().toLowerCase() + n + "@test.ifrik.test";
        String phone = "+2376910" + "%05d".formatted(n);
        users.createUser(new NewUser(email, phone, role.name() + " " + n, PASSWORD, role, null));
        return login(email, PASSWORD);
    }

    public Session login(String login, String password) {
        String token = provider.login(login, password).orElseThrow();
        return new Session(provider.idOf(login).toString(), token, login, null);
    }

    // ------------------------------------------------------------------ KYC

    public Map<String, Object> completeDraft(String country, String phone, String email) {
        Map<String, Object> draft = new LinkedHashMap<>();
        draft.put("profileType", "INDIVIDUAL");
        draft.put("lastName", "Test");
        draft.put("firstNames", "Client");
        draft.put("birthDate", "1990-05-20");
        draft.put("nationality", country);
        draft.put("residenceCountry", country);
        draft.put("phone", phone);
        draft.put("email", email);
        draft.put("addressLine", "Adresse de test");
        draft.put("city", "TD".equals(country) ? "N'Djamena" : "Douala");
        draft.put("idType", "CNI");
        draft.put("idNumber", "ID-" + SEQUENCE.incrementAndGet());
        draft.put("idIssueDate", "2022-01-01");
        draft.put("idExpiryDate", LocalDate.now().plusYears(5).toString());
        draft.put("acceptedConsents", List.of(Map.of("code", "DATA_PROCESSING", "textVersion", "demo-1"),
                Map.of("code", "TERMS_OF_SERVICE", "textVersion", "demo-1")));
        return draft;
    }

    /** Dossier complet (données, recto, verso, consentements) puis soumis. Renvoie le dossier soumis. */
    public JsonNode submitKyc(Session client, String country) {
        put("/kyc/me", client.accessToken(), completeDraft(country, client.phone(), client.email()), 200);
        upload("/kyc/me/documents", client.accessToken(), Map.of("side", "FRONT"), specimen("cni-recto.png"),
                "recto.png", Map.of(), 201);
        JsonNode file = upload("/kyc/me/documents", client.accessToken(), Map.of("side", "BACK"),
                specimen("cni-verso.png"), "verso.png", Map.of(), 201);
        return post("/kyc/me/submit", client.accessToken(), Map.of("version", file.get("version").asLong()), 200);
    }

    /** Client inscrit dont le KYC est validé par l'opérateur donné. */
    public Session validatedClient(String country, Session operator) {
        Session client = registerClient(country);
        JsonNode file = submitKyc(client, country);
        post("/backoffice/kyc-files/" + file.get("id").asString() + "/validate", operator.accessToken(),
                Map.of("version", file.get("version").asLong()), 200);
        return client;
    }

    // ------------------------------------------------------------------ transferts

    public Map<String, Object> transferRequest(String origin, String destination, long amount, long expectedTotal) {
        Map<String, Object> beneficiary = new LinkedHashMap<>();
        beneficiary.put("fullName", "Bénéficiaire Test");
        beneficiary.put("phone", "CM".equals(destination) ? "+237690009999" : "+23566009999");
        beneficiary.put("payoutMethod", "BANK_TRANSFER");
        beneficiary.put("payoutDetails", Map.of("bankName", "Banque test", "accountNumber", "ACC-0001"));
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("originCountry", origin);
        request.put("destinationCountry", destination);
        request.put("amountXaf", amount);
        request.put("expectedTotalXaf", expectedTotal);
        request.put("beneficiary", beneficiary);
        return request;
    }

    /** Devis puis création ; renvoie le transfert créé (PENDING_DEPOSIT). */
    public JsonNode createTransfer(Session client, String origin, String destination, long amount) {
        JsonNode quote = post("/transfers/quote", client.accessToken(),
                Map.of("originCountry", origin, "destinationCountry", destination, "amountXaf", amount), 200);
        return post("/transfers", client.accessToken(),
                transferRequest(origin, destination, amount, quote.get("totalXaf").asLong()), 201);
    }

    public JsonNode submitProof(Session client, JsonNode transfer, int expectedStatus) {
        return upload("/transfers/" + transfer.get("id").asString() + "/deposit-proofs", client.accessToken(),
                Map.of("version", transfer.get("version").asString(), "depositDate",
                        LocalDate.now(BusinessTime.ZONE).toString()),
                specimen("bordereau-depot.png"), "bordereau.png", Map.of(), expectedStatus);
    }

    public JsonNode staffAction(Session staff, JsonNode transfer, String action, String reason, int expectedStatus) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("version", transfer.get("version").asLong());
        if (reason != null) {
            body.put("reason", reason);
        }
        return post("/backoffice/transfers/" + transfer.get("id").asString() + "/" + action, staff.accessToken(),
                body, expectedStatus);
    }

    public static List<String> texts(JsonNode array, String field) {
        List<String> values = new ArrayList<>();
        array.forEach(n -> values.add(n.get(field).asString()));
        return values;
    }

    /** Valeurs d'une liste de textes. */
    public static List<String> values(JsonNode array) {
        List<String> values = new ArrayList<>();
        array.forEach(n -> values.add(n.asString()));
        return values;
    }

    public static byte[] specimen(String name) {
        try (InputStream in = new ClassPathResource("demo/" + name).getInputStream()) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
