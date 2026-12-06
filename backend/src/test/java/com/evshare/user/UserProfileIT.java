package com.evshare.user;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * User, profile, address and host-capability APIs end to end with real tokens against
 * MySQL 8.4 (Testcontainers): own-data access, admin access, validation, privacy of the
 * responses and the database effects. Skipped without Docker.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
class UserProfileIT {

    static final String PASSWORD = "Charge-2026";
    static final String ORIGIN = "http://localhost:5173";
    static final String PHOTO_UUID = "3f2a1c9e-8d4b-4e7a-9c1d-2b5e6f7a8b9c";
    static final AtomicInteger SEQ = new AtomicInteger();

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbc;

    final JsonMapper json = JsonMapper.builder().build();
    final HttpClient client = HttpClient.newHttpClient();

    // ------------------------------------------------------------ users

    @Test
    void ownAccountShowsRolesAndProfileButNoSecrets() throws Exception {
        Account a = account(true);
        Res me = get("/api/v1/users/me", a.token);
        assertThat(me.status).isEqualTo(200);
        assertThat(me.body.get("id").asLong()).isEqualTo(a.id);
        assertThat(me.body.get("email").asString()).isEqualTo(a.email);
        assertThat(me.body.get("status").asString()).isEqualTo("ACTIVE");
        assertThat(texts(me.body.get("roles"))).containsExactly("DRIVER");
        assertThat(me.body.get("createdAt")).isNotNull();
        assertThat(me.body.get("profile").get("fullName").asString()).isEqualTo("Test User");
        assertThat(me.body.get("profile").get("preferredLocale").asString()).isEqualTo("en-IN");
        assertNoSecrets(me.raw);

        Res roles = get("/api/v1/users/me/roles", a.token);
        assertThat(roles.body.get("userId").asLong()).isEqualTo(a.id);
        assertThat(texts(roles.body.get("roles"))).containsExactly("DRIVER");
    }

    @Test
    void usersCannotReadOtherAccountsButAdminsCan() throws Exception {
        Account a = account(true);
        Account b = account(true);
        Account admin = admin();
        for (String path : List.of("/api/v1/users/" + a.id, "/api/v1/users/" + a.id + "/roles",
                "/api/v1/users/" + a.id + "/addresses")) {
            Res denied = get(path, b.token);
            assertThat(denied.status).as(path).isEqualTo(403);
            assertThat(denied.code()).isEqualTo("FORBIDDEN");
            assertThat(get(path, admin.token).status).as(path).isEqualTo(200);
        }
        assertThat(get("/api/v1/users/" + a.id, a.token).status).as("own id").isEqualTo(200);
        Res viewed = get("/api/v1/users/" + a.id, admin.token);
        assertThat(viewed.body.get("email").asString()).isEqualTo(a.email);
        assertNoSecrets(viewed.raw);
        assertThat(get("/api/v1/users/999999999", admin.token).status).isEqualTo(404);
    }

    @Test
    void adminSearchFiltersByTextStatusAndRole() throws Exception {
        Account admin = admin();
        Account a = account(true);
        put("/api/v1/profile", Map.of("fullName", "Zebunnisa Quorum " + a.id), a.token);
        assertThat(get("/api/v1/users", a.token).status).as("drivers cannot list").isEqualTo(403);

        Res byName = get("/api/v1/users?q=zebunnisa%20quorum%20" + a.id, admin.token);
        assertThat(byName.status).isEqualTo(200);
        assertThat(byName.body.get("totalItems").asLong()).isEqualTo(1);
        JsonNode row = byName.body.get("items").get(0);
        assertThat(row.get("id").asLong()).isEqualTo(a.id);
        assertThat(row.get("fullName").asString()).isEqualTo("Zebunnisa Quorum " + a.id);
        assertThat(texts(row.get("roles"))).containsExactly("DRIVER");
        assertNoSecrets(byName.raw);

        Res byEmail = get("/api/v1/users?q=" + a.email.toUpperCase() + "&status=ACTIVE&role=DRIVER", admin.token);
        assertThat(byEmail.body.get("totalItems").asLong()).isEqualTo(1);
        assertThat(get("/api/v1/users?q=" + a.email + "&role=HOST", admin.token).body.get("totalItems").asLong())
                .isZero();
        assertThat(get("/api/v1/users?q=%25", admin.token).body.get("totalItems").asLong())
                .as("% is matched literally").isZero();
        Res admins = get("/api/v1/users?role=ADMIN&size=100", admin.token);
        assertThat(admins.body.get("items").valueStream().map(n -> n.get("id").asLong())).contains(admin.id);
    }

    @Test
    void passwordChangeInTheUsersGroupLogsOutOtherSessions() throws Exception {
        Account a = account(true);
        String other = login(a.email, PASSWORD);
        Res wrong = post("/api/v1/users/me/password", Map.of("currentPassword", "Nope-2026", "newPassword",
                "Fresh-Pass-2027"), a.token);
        assertThat(wrong.status).isEqualTo(400);
        assertThat(wrong.body.get("fieldErrors").get(0).get("field").asString()).isEqualTo("currentPassword");

        Res changed = post("/api/v1/users/me/password", Map.of("currentPassword", PASSWORD, "newPassword",
                "Fresh-Pass-2027"), a.token);
        assertThat(changed.status).isEqualTo(200);
        assertThat(changed.headers.firstValue("Cache-Control")).contains("no-store");
        String fresh = changed.body.get("accessToken").asString();
        assertThat(get("/api/v1/users/me", fresh).status).isEqualTo(200);
        assertThat(get("/api/v1/users/me", other).status).as("other session").isEqualTo(401);
        assertThat(login(a.email, "Fresh-Pass-2027")).isNotBlank();
    }

    @Test
    void adminDeactivatesAndReactivatesThroughTheUsersGroup() throws Exception {
        Account admin = admin();
        Account a = account(true);
        Res byUser = post("/api/v1/users/" + admin.id + "/deactivate", Map.of("reason", "x"), a.token);
        assertThat(byUser.status).as("non-admin").isEqualTo(403);
        Res self = post("/api/v1/users/" + a.id + "/deactivate", Map.of("reason", "x"), a.token);
        assertThat(self.status).as("users cannot use the admin action on themselves either").isEqualTo(403);

        Res noReason = post("/api/v1/users/" + a.id + "/deactivate", Map.of("reason", " "), admin.token);
        assertThat(noReason.status).isEqualTo(400);

        Res off = post("/api/v1/users/" + a.id + "/deactivate", Map.of("reason", "Chargeback fraud"), admin.token);
        assertThat(off.status).isEqualTo(200);
        assertThat(off.body.get("status").asString()).isEqualTo("SUSPENDED");
        Res blocked = get("/api/v1/profile", a.token);
        assertThat(blocked.status).isEqualTo(403);
        assertThat(blocked.code()).isEqualTo("ACCOUNT_SUSPENDED");
        assertThat(get("/api/v1/users/" + a.id, admin.token).body.get("status").asString()).isEqualTo("SUSPENDED");

        Res on = post("/api/v1/users/" + a.id + "/activate", Map.of("reason", "Resolved"), admin.token);
        assertThat(on.body.get("status").asString()).isEqualTo("ACTIVE");
        assertThat(login(a.email, PASSWORD)).isNotBlank();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM admin_audit_logs WHERE target_id = ? "
                + "AND action IN ('USER_SUSPENDED', 'USER_REACTIVATED')", Integer.class, a.id)).isEqualTo(2);
    }

    // ------------------------------------------------------------ profile

    @Test
    void personalInformationIsUpdated() throws Exception {
        Account a = account(false);
        Res profile = get("/api/v1/profile", a.token);
        assertThat(profile.status).as("unverified users can manage their profile").isEqualTo(200);
        assertThat(profile.body.get("userId").asLong()).isEqualTo(a.id);

        Map<String, Object> body = new HashMap<>();
        body.put("fullName", "  Asha Rao ");
        body.put("city", " Pune ");
        body.put("preferredLocale", "hi-IN");
        body.put("email", "hijack@evshare.test");
        Res updated = put("/api/v1/profile", body, a.token);
        assertThat(updated.status).as(updated.raw).isEqualTo(200);
        assertThat(updated.body.get("fullName").asString()).isEqualTo("Asha Rao");
        assertThat(updated.body.get("city").asString()).isEqualTo("Pune");
        assertThat(updated.body.get("preferredLocale").asString()).isEqualTo("hi-IN");
        assertThat(updated.body.get("email").asString()).as("email is read-only").isEqualTo(a.email);
        assertThat(jdbc.queryForObject("SELECT city FROM user_profiles WHERE user_id = ?", String.class, a.id))
                .isEqualTo("Pune");

        Res cleared = put("/api/v1/profile", Map.of("fullName", "Asha Rao", "city", ""), a.token);
        assertThat(cleared.body.get("city")).isNull();
        assertThat(cleared.body.get("preferredLocale").asString()).as("kept").isEqualTo("hi-IN");

        Res invalid = put("/api/v1/profile", Map.of("fullName", ""), a.token);
        assertThat(invalid.status).isEqualTo(400);
        assertThat(invalid.code()).isEqualTo("VALIDATION_FAILED");
    }

    @Test
    void mobileNumberIsNormalisedAndBecomesUnverifiedWhenChanged() throws Exception {
        Account a = account(true);
        Res phone = put("/api/v1/profile/phone", Map.of("phone", "+91 98765-43210"), a.token);
        assertThat(phone.status).isEqualTo(200);
        assertThat(phone.body.get("phone").asString()).isEqualTo("+919876543210");
        assertThat(phone.body.get("phoneVerified").asBoolean()).isFalse();

        jdbc.update("UPDATE user_profiles SET phone_verified_at = NOW(6) WHERE user_id = ?", a.id);
        assertThat(put("/api/v1/profile/phone", Map.of("phone", "+919876543210"), a.token)
                .body.get("phoneVerified").asBoolean()).as("same number").isTrue();
        assertThat(put("/api/v1/profile/phone", Map.of("phone", "+919812345678"), a.token)
                .body.get("phoneVerified").asBoolean()).as("new number").isFalse();

        Res invalid = put("/api/v1/profile/phone", Map.of("phone", "98123 45678"), a.token);
        assertThat(invalid.status).isEqualTo(400);
        assertThat(invalid.body.get("fieldErrors").get(0).get("code").asString()).isEqualTo("INVALID_PHONE");
    }

    @Test
    void photoReferenceMustBelongToTheCaller() throws Exception {
        Account a = account(true);
        Account b = account(true);
        String own = "avatars/" + a.id + "/" + PHOTO_UUID + ".jpg";
        Res set = put("/api/v1/profile/photo", Map.of("photoKey", own), a.token);
        assertThat(set.status).isEqualTo(200);
        assertThat(set.body.get("photoKey").asString()).isEqualTo(own);

        Res foreign = put("/api/v1/profile/photo", Map.of("photoKey", "avatars/" + b.id + "/" + PHOTO_UUID + ".jpg"),
                a.token);
        assertThat(foreign.status).isEqualTo(400);
        assertThat(foreign.body.get("fieldErrors").get(0).get("code").asString()).isEqualTo("INVALID_PHOTO_KEY");

        Res removed = send("DELETE", "/api/v1/profile/photo", null, a.token);
        assertThat(removed.status).isEqualTo(200);
        assertThat(removed.body.get("photoKey")).isNull();
        assertThat(jdbc.queryForObject("SELECT avatar_storage_key FROM user_profiles WHERE user_id = ?", String.class,
                a.id)).isNull();
    }

    // ------------------------------------------------------------ addresses

    @Test
    void addressesAreCreatedReadUpdatedAndSoftDeleted() throws Exception {
        Account a = account(true);
        Res created = post("/api/v1/addresses", address("HOME", "560038"), a.token);
        assertThat(created.status).as(created.raw).isEqualTo(201);
        long id = created.body.get("id").asLong();
        assertThat(created.headers.firstValue("Location")).contains("/api/v1/addresses/" + id);
        assertThat(created.body.get("countryCode").asString()).isEqualTo("IN");
        assertThat(created.body.get("latitude").decimalValue()).isEqualByComparingTo("12.971599");

        assertThat(get("/api/v1/addresses/" + id, a.token).body.get("line1").asString()).isEqualTo("12 MG Road");
        Map<String, Object> billing = address("BILLING", "560001");
        billing.put("label", "Office");
        billing.remove("latitude");
        billing.remove("longitude");
        Res updated = put("/api/v1/addresses/" + id, billing, a.token);
        assertThat(updated.status).isEqualTo(200);
        assertThat(updated.body.get("type").asString()).isEqualTo("BILLING");
        assertThat(updated.body.get("latitude")).isNull();

        Res list = get("/api/v1/addresses", a.token);
        assertThat(list.body.size()).isEqualTo(1);
        assertThat(send("DELETE", "/api/v1/addresses/" + id, null, a.token).status).isEqualTo(204);
        assertThat(get("/api/v1/addresses", a.token).body.size()).isZero();
        assertThat(get("/api/v1/addresses/" + id, a.token).status).isEqualTo(404);
        assertThat(jdbc.queryForObject("SELECT deleted_at IS NOT NULL FROM addresses WHERE id = ?", Boolean.class, id))
                .as("soft delete keeps the row").isTrue();
    }

    @Test
    void otherUsersAddressesAreInvisible() throws Exception {
        Account a = account(true);
        Account b = account(true);
        long id = post("/api/v1/addresses", address("HOME", "560038"), a.token).body.get("id").asLong();
        assertThat(get("/api/v1/addresses/" + id, b.token).status).isEqualTo(404);
        assertThat(put("/api/v1/addresses/" + id, address("HOME", "560038"), b.token).status).isEqualTo(404);
        assertThat(send("DELETE", "/api/v1/addresses/" + id, null, b.token).status).isEqualTo(404);
        assertThat(get("/api/v1/addresses", b.token).body.size()).isZero();
        assertThat(get("/api/v1/addresses/" + id, a.token).status).as("still there").isEqualTo(200);

        long site = jdbc.queryForObject("SELECT id FROM addresses WHERE id = ?", Long.class, id);
        jdbc.update("UPDATE addresses SET address_type = 'CHARGER_SITE' WHERE id = ?", site);
        assertThat(get("/api/v1/addresses/" + id, a.token).status).as("charger sites are not managed here")
                .isEqualTo(404);
    }

    @Test
    void addressValidationAndLimit() throws Exception {
        Account a = account(true);
        Res site = post("/api/v1/addresses", address("CHARGER_SITE", "560038"), a.token);
        assertThat(site.status).isEqualTo(400);
        assertThat(site.body.get("fieldErrors").get(0).get("field").asString()).isEqualTo("type");
        Res pin = post("/api/v1/addresses", address("HOME", "56003"), a.token);
        assertThat(pin.body.get("fieldErrors").get(0).get("code").asString()).isEqualTo("INVALID_PIN_CODE");
        Map<String, Object> half = address("HOME", "560038");
        half.remove("longitude");
        assertThat(post("/api/v1/addresses", half, a.token).status).isEqualTo(400);
        Res badType = post("/api/v1/addresses", Map.of("type", "CASTLE"), a.token);
        assertThat(badType.status).isEqualTo(400);

        for (int i = 0; i < 10; i++) {
            assertThat(post("/api/v1/addresses", address("HOME", "560038"), a.token).status).isEqualTo(201);
        }
        Res eleventh = post("/api/v1/addresses", address("HOME", "560038"), a.token);
        assertThat(eleventh.status).isEqualTo(422);
        assertThat(eleventh.code()).isEqualTo("ADDRESS_LIMIT_REACHED");
    }

    // ------------------------------------------------------------ host capability

    @Test
    void driverEnablesHostCapabilityOnTheSameAccount() throws Exception {
        Account pending = account(false);
        Map<String, Object> request = Map.of("displayName", "Asha's Garage", "bio", "Covered parking",
                "acceptHostTerms", true);
        Res unverified = post("/api/v1/users/me/host-capability", request, pending.token);
        assertThat(unverified.status).isEqualTo(403);
        assertThat(unverified.code()).isEqualTo("EMAIL_NOT_VERIFIED");

        Account a = account(true);
        assertThat(get("/api/v1/users/me/host-capability", a.token).status).isEqualTo(404);
        Res noName = post("/api/v1/users/me/host-capability", Map.of("acceptHostTerms", true), a.token);
        assertThat(noName.status).isEqualTo(400);
        Res noPhone = post("/api/v1/users/me/host-capability", request, a.token);
        assertThat(noPhone.status).isEqualTo(422);
        assertThat(noPhone.code()).isEqualTo("PHONE_REQUIRED");
        assertThat(get("/api/v1/host/chargers", a.token).status).as("not a host yet").isEqualTo(403);

        put("/api/v1/profile/phone", Map.of("phone", "+919876543210"), a.token);
        Res enabled = post("/api/v1/users/me/host-capability", request, a.token);
        assertThat(enabled.status).as(enabled.raw).isEqualTo(200);
        assertThat(enabled.body.get("status").asString()).as("onboarding starts as a draft").isEqualTo("DRAFT");
        assertThat(enabled.body.get("hostType").asString()).isEqualTo("INDIVIDUAL");
        assertThat(enabled.body.get("displayName").asString()).isEqualTo("Asha's Garage");
        assertThat(texts(enabled.body.get("roles"))).containsExactly("DRIVER", "HOST");
        assertThat(enabled.raw).doesNotContain("payout");

        // Roles are read per request, so the same access token now passes the HOST rule.
        assertThat(get("/api/v1/host/chargers", a.token).status).as("HOST rule passed: own (empty) listings")
                .isEqualTo(200);
        assertThat(texts(get("/api/v1/users/me/roles", a.token).body.get("roles"))).containsExactly("DRIVER", "HOST");

        Res again = post("/api/v1/users/me/host-capability", Map.of("displayName", "Other", "acceptHostTerms", true),
                a.token);
        assertThat(again.status).isEqualTo(200);
        assertThat(again.body.get("displayName").asString()).as("idempotent").isEqualTo("Asha's Garage");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM host_profiles WHERE user_id = ? AND status = 'DRAFT' "
                + "AND terms_accepted_at IS NOT NULL AND agreement_version IS NOT NULL", Integer.class, a.id)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM terms_acceptances WHERE user_id = ? "
                + "AND document_type = 'HOST_AGREEMENT'", Integer.class, a.id)).isEqualTo(1);

        jdbc.update("UPDATE host_profiles SET status = 'SUSPENDED', suspended_at = NOW(6) WHERE user_id = ?", a.id);
        assertThat(get("/api/v1/users/me/host-capability", a.token).body.get("status").asString())
                .isEqualTo("SUSPENDED");
        assertThat(post("/api/v1/users/me/host-capability", request, a.token).code())
                .isEqualTo("HOST_CAPABILITY_SUSPENDED");
    }

    // ------------------------------------------------------------ helpers

    record Res(int status, JsonNode body, String raw, java.net.http.HttpHeaders headers) {
        String code() {
            return body == null || body.get("code") == null ? null : body.get("code").asString();
        }
    }

    record Account(long id, String email, String token) {
    }

    private static void assertNoSecrets(String raw) {
        assertThat(raw.toLowerCase()).doesNotContain("password", "hash", "tokenversion", "failedlogin",
                "refresh", "lockeduntil", "verifiedat", "$2a$");
    }

    private static Map<String, Object> address(String type, String pin) {
        Map<String, Object> body = new HashMap<>();
        body.put("type", type);
        body.put("label", "Home");
        body.put("line1", "12 MG Road");
        body.put("locality", "Indiranagar");
        body.put("city", "Bengaluru");
        body.put("stateRegion", "Karnataka");
        body.put("postalCode", pin);
        body.put("latitude", 12.971599);
        body.put("longitude", 77.594566);
        return body;
    }

    /** Registers a user; {@code verified} marks the email verified (the verification flow is tested in AuthFlowIT). */
    private Account account(boolean verified) throws Exception {
        String email = "profile" + SEQ.incrementAndGet() + "-" + System.nanoTime() + "@evshare.test";
        Res registered = post("/api/v1/auth/register", Map.of("fullName", "Test User", "email", email, "password",
                PASSWORD, "acceptTerms", true), null);
        assertThat(registered.status).as(registered.raw).isEqualTo(201);
        long id = registered.body.get("id").asLong();
        if (verified) {
            jdbc.update("UPDATE users SET status = 'ACTIVE', email_verified_at = NOW(6) WHERE id = ?", id);
        }
        return new Account(id, email, login(email, PASSWORD));
    }

    private Account admin() throws Exception {
        Account account = account(true);
        jdbc.update("INSERT INTO user_roles (user_id, role_id) SELECT ?, id FROM roles WHERE code = 'ADMIN'",
                account.id);
        return account;
    }

    private String login(String email, String password) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/auth/login"))
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(
                        Map.of("email", email, "password", password))))
                .header("Content-Type", "application/json").header("Origin", ORIGIN).build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return json.readTree(response.body()).get("accessToken").asString();
    }

    private static List<String> texts(JsonNode array) {
        return array.valueStream().map(JsonNode::asString).toList();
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
        HttpResponse<String> response = client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        String raw = response.body();
        JsonNode node = raw == null || raw.isBlank() ? null : json.readTree(raw);
        return new Res(response.statusCode(), node, raw == null ? "" : raw, response.headers());
    }
}
