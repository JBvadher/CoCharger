package com.evshare.host;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Host onboarding end to end against MySQL 8.4 (Testcontainers) with real tokens and a
 * temporary storage directory: a driver becomes a host on the same account, completes every
 * step, submits, and an admin reviews (verify, reject + resubmit, suspend + reinstate).
 * Checks that sensitive data is encrypted at rest, never returned, and that documents are
 * deleted after the decision. Skipped without Docker.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
class HostOnboardingIT {

    static final String PASSWORD = "Charge-2026";
    static final String ORIGIN = "http://localhost:5173";
    static final String ACCOUNT_NUMBER = "509876543210";
    static final byte[] PDF = "%PDF-1.7\nmasked aadhaar test document\n%%EOF".getBytes(StandardCharsets.US_ASCII);
    static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 0, 0, 0, 13};
    static final AtomicInteger SEQ = new AtomicInteger();

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @TempDir
    static Path storageDir;

    @DynamicPropertySource
    static void storage(DynamicPropertyRegistry registry) {
        registry.add("app.storage.dir", () -> storageDir.toString());
    }

    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbc;

    final JsonMapper json = JsonMapper.builder().build();
    final HttpClient client = HttpClient.newHttpClient();

    @Test
    void driverBecomesAVerifiedHostOnTheSameAccount() throws Exception {
        Account a = driverWithPhone();
        assertThat(get("/api/v1/host/onboarding", a.token).status).as("drivers are not hosts yet").isEqualTo(403);

        Res started = post("/api/v1/users/me/host-capability", Map.of("displayName", "Asha's Garage"), a.token);
        assertThat(started.status).as(started.raw).isEqualTo(200);
        assertThat(texts(started.body.get("roles"))).containsExactly("DRIVER", "HOST");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE email = ?", Integer.class, a.email))
                .as("no second account").isEqualTo(1);

        Res draft = get("/api/v1/host/onboarding", a.token);
        assertThat(draft.status).as(draft.raw).isEqualTo(200);
        assertThat(draft.body.get("status").asString()).isEqualTo("DRAFT");
        assertThat(draft.body.get("progress").get("completedSteps").asInt()).isEqualTo(1);
        assertThat(draft.body.get("progress").get("totalSteps").asInt()).isEqualTo(7);
        assertThat(draft.body.get("progress").get("nextStep").asString()).isEqualTo("BUSINESS_DETAILS");

        Res incomplete = post("/api/v1/host/onboarding/submit", null, a.token);
        assertThat(incomplete.status).isEqualTo(422);
        assertThat(incomplete.code()).isEqualTo("HOST_ONBOARDING_INCOMPLETE");
        assertThat(texts(incomplete.body.get("details").get("missingSteps"))).containsExactly("BUSINESS_DETAILS",
                "IDENTITY_DOCUMENT", "PAYOUT_DETAILS", "HOST_AGREEMENT");

        completeIndividualSteps(a);
        Res ready = get("/api/v1/host/onboarding", a.token);
        assertThat(ready.body.get("progress").get("canSubmit").asBoolean()).isTrue();
        assertThat(ready.body.get("payout").get("accountNumberMasked").asString()).isEqualTo("XXXXXX3210");
        assertThat(ready.body.get("business").get("address").get("city").asString()).isEqualTo("Bengaluru");
        assertNoSensitiveData(ready.raw);

        // Sensitive data at rest: the account number and the document are encrypted.
        byte[] encrypted = jdbc.queryForObject("SELECT payout_account_number_enc FROM host_profiles WHERE user_id = ?",
                byte[].class, a.id);
        assertThat(new String(encrypted, StandardCharsets.ISO_8859_1)).doesNotContain(ACCOUNT_NUMBER);
        String key = jdbc.queryForObject("""
                SELECT v.document_storage_key FROM host_verifications v JOIN host_profiles h ON h.id = v.host_profile_id
                 WHERE h.user_id = ? AND v.verification_type = 'IDENTITY'""", String.class, a.id);
        Path file = storageDir.resolve(key);
        assertThat(file).exists();
        assertThat(new String(Files.readAllBytes(file), StandardCharsets.ISO_8859_1)).doesNotContain("%PDF");

        Res submitted = post("/api/v1/host/onboarding/submit", null, a.token);
        assertThat(submitted.status).as(submitted.raw).isEqualTo(200);
        assertThat(submitted.body.get("status").asString()).isEqualTo("SUBMITTED");
        assertThat(submitted.body.get("progress").get("nextStep").asString()).isEqualTo("VERIFICATION");
        Res locked = put("/api/v1/host/onboarding/profile", Map.of("hostType", "INDIVIDUAL", "displayName", "X"),
                a.token);
        assertThat(locked.status).isEqualTo(409);
        assertThat(locked.code()).isEqualTo("HOST_ONBOARDING_LOCKED");

        // Admin review.
        Account admin = admin();
        long hostId = submitted.body.get("hostProfileId").asLong();
        assertThat(get("/api/v1/admin/hosts", a.token).status).as("hosts cannot review").isEqualTo(403);
        Res queue = get("/api/v1/admin/hosts?size=100", admin.token);
        assertThat(queue.status).as(queue.raw).isEqualTo(200);
        assertThat(queue.body.get("items").valueStream().map(n -> n.get("hostProfileId").asLong())).contains(hostId);
        Res detail = get("/api/v1/admin/hosts/" + hostId, admin.token);
        assertThat(detail.body.get("account").get("email").asString()).isEqualTo(a.email);
        assertThat(detail.body.get("account").get("phone").asString()).isEqualTo("+919876543210");
        assertNoSensitiveData(detail.raw);

        Res early = post("/api/v1/admin/hosts/" + hostId + "/approve", null, admin.token);
        assertThat(early.status).isEqualTo(409);
        assertThat(early.code()).isEqualTo("HOST_STATUS_CONFLICT");
        Res reviewing = post("/api/v1/admin/hosts/" + hostId + "/start-review", null, admin.token);
        assertThat(reviewing.body.get("onboarding").get("status").asString()).isEqualTo("UNDER_REVIEW");

        JsonNode identity = check(reviewing.body.get("onboarding"), "IDENTITY");
        assertThat(identity.get("documentOnFile").asBoolean()).isTrue();
        assertThat(identity.get("last4").asString()).isEqualTo("1234");
        HttpResponse<byte[]> document = download("/api/v1/admin/hosts/" + hostId + "/verifications/"
                + identity.get("id").asLong() + "/document", admin.token);
        assertThat(document.statusCode()).isEqualTo(200);
        assertThat(document.body()).isEqualTo(PDF);
        assertThat(document.headers().firstValue("Content-Type")).hasValue("application/pdf");
        assertThat(document.headers().firstValue("Cache-Control").orElse("")).contains("no-store");
        assertThat(document.headers().firstValue("Content-Disposition").orElse("")).startsWith("attachment");

        Res approved = post("/api/v1/admin/hosts/" + hostId + "/approve", null, admin.token);
        assertThat(approved.status).as(approved.raw).isEqualTo(200);
        JsonNode verified = approved.body.get("onboarding");
        assertThat(verified.get("status").asString()).isEqualTo("VERIFIED");
        assertThat(verified.get("verifiedAt")).isNotNull();
        assertThat(verified.get("progress").get("percent").asInt()).isEqualTo(100);
        assertThat(verified.get("verifications").valueStream().map(v -> v.get("status").asString()))
                .containsOnly("APPROVED");
        assertThat(check(verified, "IDENTITY").get("documentOnFile").asBoolean()).isFalse();
        assertThat(file).as("document deleted after the decision").doesNotExist();
        assertThat(jdbc.queryForList("""
                SELECT action FROM admin_audit_logs WHERE target_type IN ('HOST_PROFILE', 'HOST_VERIFICATION')
                   AND actor_user_id = ? ORDER BY id""", String.class, admin.id))
                .containsExactly("HOST_REVIEW_STARTED", "HOST_DOCUMENT_VIEWED", "HOST_VERIFIED");

        // A verified host may change name and bio, not verified details.
        Res renamed = put("/api/v1/host/onboarding/profile",
                Map.of("hostType", "INDIVIDUAL", "displayName", "Asha EV Point", "bio", "Covered"), a.token);
        assertThat(renamed.status).as(renamed.raw).isEqualTo(200);
        assertThat(renamed.body.get("displayName").asString()).isEqualTo("Asha EV Point");
        assertThat(put("/api/v1/host/onboarding/payout", payout(), a.token).code()).isEqualTo("HOST_ONBOARDING_LOCKED");
        assertThat(get("/api/v1/users/me/host-capability", a.token).body.get("status").asString())
                .isEqualTo("VERIFIED");
    }

    @Test
    void rejectedBusinessApplicationIsFixedAndResubmitted() throws Exception {
        Account a = driverWithPhone();
        post("/api/v1/users/me/host-capability", Map.of("displayName", "Rao EV", "hostType", "BUSINESS",
                "acceptHostTerms", true), a.token);
        long addressId = post("/api/v1/addresses", address(), a.token).body.get("id").asLong();
        Res noLegalName = put("/api/v1/host/onboarding/business-details", Map.of("addressId", addressId), a.token);
        assertThat(noLegalName.status).isEqualTo(400);
        Res business = put("/api/v1/host/onboarding/business-details", Map.of("addressId", addressId,
                "legalName", "Rao EV Charging LLP", "gstin", "29ABCDE1234F1Z5"), a.token);
        assertThat(business.status).as(business.raw).isEqualTo(200);
        upload(a.token, "PAN", "234F", PDF);
        put("/api/v1/host/onboarding/payout", payout(), a.token);
        Res missingBusinessDoc = post("/api/v1/host/onboarding/submit", null, a.token);
        assertThat(texts(missingBusinessDoc.body.get("details").get("missingSteps")))
                .containsExactly("BUSINESS_DOCUMENT");
        Res gst = upload(a.token, "GST_CERTIFICATE", "1Z5", PNG);
        assertThat(gst.status).isEqualTo(400);
        gst = upload(a.token, "GST_CERTIFICATE", "F1Z5", PNG);
        assertThat(gst.status).as(gst.raw).isEqualTo(200);
        long hostId = post("/api/v1/host/onboarding/submit", null, a.token).body.get("hostProfileId").asLong();

        Account admin = admin();
        Res noReason = post("/api/v1/admin/hosts/" + hostId + "/reject", Map.of("reason", " "), admin.token);
        assertThat(noReason.status).isEqualTo(400);
        Res rejected = post("/api/v1/admin/hosts/" + hostId + "/reject",
                Map.of("reason", "GST certificate is not readable"), admin.token);
        assertThat(rejected.status).as(rejected.raw).isEqualTo(200);
        assertThat(storedFiles(hostId)).as("files deleted after rejection").isEmpty();

        Res seen = get("/api/v1/host/onboarding", a.token);
        assertThat(seen.body.get("status").asString()).isEqualTo("REJECTED");
        assertThat(seen.body.get("rejectionReason").asString()).isEqualTo("GST certificate is not readable");
        assertThat(seen.body.get("progress").get("canSubmit").asBoolean()).as("documents must be uploaded again")
                .isFalse();

        upload(a.token, "PAN", "234F", PDF);
        upload(a.token, "UDYAM_CERTIFICATE", "0042", PDF);
        Res resubmitted = post("/api/v1/host/onboarding/submit", null, a.token);
        assertThat(resubmitted.status).as(resubmitted.raw).isEqualTo(200);
        assertThat(resubmitted.body.get("status").asString()).isEqualTo("SUBMITTED");
        assertThat(resubmitted.body.has("rejectionReason")).isFalse();
        assertThat(resubmitted.body.get("verifications").valueStream()
                .filter(v -> v.get("status").asString().equals("PENDING")).count()).isEqualTo(3);
        assertThat(storedFiles(hostId)).hasSize(2);
    }

    @Test
    void reviewRulesSuspensionAndUploadValidation() throws Exception {
        Account admin = admin();
        // An admin who is also a host cannot review their own application.
        put("/api/v1/profile/phone", Map.of("phone", "+919800000001"), admin.token);
        post("/api/v1/users/me/host-capability", Map.of("displayName", "Admin host"), admin.token);
        completeIndividualSteps(admin);
        long ownId = post("/api/v1/host/onboarding/submit", null, admin.token).body.get("hostProfileId").asLong();
        assertThat(post("/api/v1/admin/hosts/" + ownId + "/start-review", null, admin.token).code())
                .isEqualTo("SELF_ACTION_NOT_ALLOWED");

        Account a = driverWithPhone();
        post("/api/v1/users/me/host-capability", Map.of("displayName", "Asha"), a.token);
        Res html = upload(a.token, "AADHAAR", "1234", "<html><script>x</script>".getBytes(StandardCharsets.UTF_8));
        assertThat(html.status).isEqualTo(400);
        assertThat(html.body.get("fieldErrors").get(0).get("code").asString()).isEqualTo("INVALID_DOCUMENT_FILE");
        byte[] big = new byte[5 * 1024 * 1024 + 10];
        System.arraycopy(PDF, 0, big, 0, PDF.length);
        Res tooBig = upload(a.token, "AADHAAR", "1234", big);
        assertThat(tooBig.status).isEqualTo(413);
        assertThat(tooBig.code()).isEqualTo("PAYLOAD_TOO_LARGE");
        Res badType = upload(a.token, "SELFIE", "1234", PDF);
        assertThat(badType.status).isEqualTo(400);

        completeIndividualSteps(a);
        long hostId = post("/api/v1/host/onboarding/submit", null, a.token).body.get("hostProfileId").asLong();
        post("/api/v1/admin/hosts/" + hostId + "/start-review", null, admin.token);
        post("/api/v1/admin/hosts/" + hostId + "/approve", null, admin.token);

        Res suspended = post("/api/v1/admin/hosts/" + hostId + "/suspend", Map.of("reason", "Safety complaint"),
                admin.token);
        assertThat(suspended.body.get("onboarding").get("status").asString()).isEqualTo("SUSPENDED");
        assertThat(get("/api/v1/host/onboarding", a.token).body.get("suspensionReason").asString())
                .isEqualTo("Safety complaint");
        assertThat(put("/api/v1/host/onboarding/profile", Map.of("hostType", "INDIVIDUAL", "displayName", "Y"),
                a.token).code()).isEqualTo("HOST_CAPABILITY_SUSPENDED");
        assertThat(get("/api/v1/vehicles", a.token).status).as("still a driver").isEqualTo(200);
        assertThat(post("/api/v1/admin/hosts/" + hostId + "/suspend", Map.of("reason", "again"), admin.token).code())
                .isEqualTo("HOST_STATUS_CONFLICT");

        Res reinstated = post("/api/v1/admin/hosts/" + hostId + "/reinstate", Map.of("reason", "Resolved"),
                admin.token);
        assertThat(reinstated.body.get("onboarding").get("status").asString()).isEqualTo("VERIFIED");
        assertThat(get("/api/v1/admin/hosts?status=VERIFIED&size=100", admin.token).body.get("items").valueStream()
                .map(n -> n.get("hostProfileId").asLong())).contains(hostId);
        assertThat(get("/api/v1/admin/hosts/999999999", admin.token).status).isEqualTo(404);
    }

    // ------------------------------------------------------------ helpers

    record Res(int status, JsonNode body, String raw) {
        String code() {
            return body == null || body.get("code") == null ? null : body.get("code").asString();
        }
    }

    record Account(long id, String email, String token) {
    }

    private void completeIndividualSteps(Account a) throws Exception {
        Res address = post("/api/v1/addresses", address(), a.token);
        assertThat(address.status).as(address.raw).isEqualTo(201);
        Res business = put("/api/v1/host/onboarding/business-details",
                Map.of("addressId", address.body.get("id").asLong()), a.token);
        assertThat(business.status).as(business.raw).isEqualTo(200);
        Res uploaded = upload(a.token, "AADHAAR", "1234", PDF);
        assertThat(uploaded.status).as(uploaded.raw).isEqualTo(200);
        Res payout = put("/api/v1/host/onboarding/payout", payout(), a.token);
        assertThat(payout.status).as(payout.raw).isEqualTo(200);
        String version = get("/api/v1/host/onboarding", a.token).body.get("agreement").get("currentVersion").asString();
        Res agreed = post("/api/v1/host/onboarding/agreement", Map.of("version", version, "accept", true), a.token);
        assertThat(agreed.status).as(agreed.raw).isEqualTo(200);
    }

    private static Map<String, Object> payout() {
        return Map.of("accountHolderName", "Asha Rao", "bankName", "HDFC Bank", "accountNumber", ACCOUNT_NUMBER,
                "ifsc", "HDFC0001234");
    }

    private static void assertNoSensitiveData(String raw) {
        assertThat(raw).doesNotContain(ACCOUNT_NUMBER, "private/", "payoutAccountNumberEnc", "storageKey");
    }

    private static JsonNode check(JsonNode onboarding, String type) {
        return onboarding.get("verifications").valueStream().filter(v -> v.get("type").asString().equals(type))
                .reduce((first, second) -> second).orElseThrow();
    }

    private List<Path> storedFiles(long hostId) throws Exception {
        Path dir = storageDir.resolve("private").resolve("host-verifications").resolve(Long.toString(hostId));
        if (!Files.exists(dir)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(dir)) {
            return files.toList();
        }
    }

    private static Map<String, Object> address() {
        Map<String, Object> body = new HashMap<>();
        body.put("type", "HOME");
        body.put("label", "Home");
        body.put("line1", "12 MG Road");
        body.put("city", "Bengaluru");
        body.put("stateRegion", "Karnataka");
        body.put("postalCode", "560038");
        return body;
    }

    private Account driverWithPhone() throws Exception {
        Account account = account();
        Res phone = put("/api/v1/profile/phone", Map.of("phone", "+919876543210"), account.token);
        assertThat(phone.status).as(phone.raw).isEqualTo(200);
        return account;
    }

    private Account account() throws Exception {
        String email = "host" + SEQ.incrementAndGet() + "-" + System.nanoTime() + "@evshare.test";
        Res registered = post("/api/v1/auth/register", Map.of("fullName", "Asha Rao", "email", email, "password",
                PASSWORD, "acceptTerms", true), null);
        assertThat(registered.status).as(registered.raw).isEqualTo(201);
        long id = registered.body.get("id").asLong();
        jdbc.update("UPDATE users SET status = 'ACTIVE', email_verified_at = NOW(6) WHERE id = ?", id);
        return new Account(id, email, login(email));
    }

    private Account admin() throws Exception {
        Account account = account();
        jdbc.update("INSERT INTO user_roles (user_id, role_id) SELECT ?, id FROM roles WHERE code = 'ADMIN'",
                account.id);
        return account;
    }

    private String login(String email) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/auth/login"))
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(
                        Map.of("email", email, "password", PASSWORD))))
                .header("Content-Type", "application/json").header("Origin", ORIGIN).build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return json.readTree(response.body()).get("accessToken").asString();
    }

    private static List<String> texts(JsonNode array) {
        return array.valueStream().map(JsonNode::asString).toList();
    }

    private Res upload(String token, String documentType, String last4, byte[] content) throws Exception {
        String boundary = "----evshare" + UUID.randomUUID();
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        for (Map.Entry<String, String> field : Map.of("documentType", documentType, "documentLast4", last4).entrySet()) {
            body.writeBytes(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + field.getKey()
                    + "\"\r\n\r\n" + field.getValue() + "\r\n").getBytes(StandardCharsets.UTF_8));
        }
        body.writeBytes(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"doc.pdf\""
                + "\r\nContent-Type: application/octet-stream\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        body.writeBytes(content);
        body.writeBytes(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port
                        + "/api/v1/host/onboarding/documents"))
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .header("Authorization", "Bearer " + token).build();
        return toRes(client.send(request, HttpResponse.BodyHandlers.ofString()));
    }

    private HttpResponse<byte[]> download(String path, String token) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET()
                .header("Authorization", "Bearer " + token).build();
        return client.send(request, HttpResponse.BodyHandlers.ofByteArray());
    }

    private Res get(String path, String token) throws Exception {
        return send("GET", path, null, token);
    }

    private Res post(String path, Object body, String token) throws Exception {
        return send("POST", path, body, token);
    }

    private Res put(String path, Object body, String token) throws Exception {
        return send("PUT", path, body, token);
    }

    private Res send(String method, String path, Object body, String token) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)))
                .header("Content-Type", "application/json");
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        return toRes(client.send(builder.build(), HttpResponse.BodyHandlers.ofString()));
    }

    private Res toRes(HttpResponse<String> response) {
        String raw = response.body() == null ? "" : response.body();
        JsonNode node = raw.isBlank() ? null : json.readTree(raw);
        return new Res(response.statusCode(), node, raw);
    }
}
