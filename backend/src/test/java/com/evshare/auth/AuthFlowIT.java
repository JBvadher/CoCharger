package com.evshare.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * End-to-end authentication against the running application and MySQL 8.4 (Testcontainers):
 * registration, email verification, login, lockout, refresh rotation and reuse detection,
 * logout, password reset and change, admin deactivation, and role restrictions with real
 * tokens. Each test uses its own email addresses. Skipped without Docker.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
class AuthFlowIT {

    static final String PASSWORD = "Charge-2026";
    static final String ORIGIN = "http://localhost:5173";
    static final AtomicInteger SEQ = new AtomicInteger();

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    AuthTokenCleanupJob cleanupJob;

    @MockitoSpyBean
    AuthEmailSender emailSender;

    final JsonMapper json = JsonMapper.builder().build();
    final HttpClient client = HttpClient.newHttpClient();

    // ------------------------------------------------------------ registration and verification

    @Test
    void registerVerifyLoginAndReadAccount() throws Exception {
        String email = email();
        Res registered = post("/api/v1/auth/register", Map.of("fullName", "Asha Rao", "email", email.toUpperCase(),
                "password", PASSWORD, "acceptTerms", true), null, null);
        assertThat(registered.status).isEqualTo(201);
        assertThat(registered.body.get("email").asString()).isEqualTo(email);
        assertThat(registered.body.get("status").asString()).isEqualTo("PENDING_VERIFICATION");
        assertThat(registered.body.get("emailVerified").asBoolean()).isFalse();
        assertThat(texts(registered.body.get("roles"))).containsExactly("DRIVER");

        Map<String, Object> row = jdbc.queryForMap("SELECT id, password_hash FROM users WHERE email = ?", email);
        long userId = ((Number) row.get("id")).longValue();
        assertThat((String) row.get("password_hash")).startsWith("$2a$12$").doesNotContain(PASSWORD);
        assertThat(jdbc.queryForObject("SELECT full_name FROM user_profiles WHERE user_id = ?", String.class, userId))
                .isEqualTo("Asha Rao");
        assertThat(jdbc.queryForList("SELECT document_type FROM terms_acceptances WHERE user_id = ?", String.class,
                userId)).containsExactlyInAnyOrder("TERMS_OF_SERVICE", "PRIVACY_POLICY");

        // Unverified users can log in (FR-AUTH-08)
        Session session = login(email, PASSWORD);
        assertThat(session.body.get("user").get("emailVerified").asBoolean()).isFalse();

        String token = verificationToken(email);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM email_verification_tokens WHERE token_hash = ?",
                Integer.class, SecureTokens.hash(token))).isEqualTo(1);
        assertThat(post("/api/v1/auth/verify-email", Map.of("token", token), null, null).status).isEqualTo(204);
        Res reused = post("/api/v1/auth/verify-email", Map.of("token", token), null, null);
        assertThat(reused.status).isEqualTo(400);
        assertThat(reused.code()).isEqualTo("INVALID_OR_EXPIRED_TOKEN");

        Res me = get("/api/v1/me", session.accessToken);
        assertThat(me.status).isEqualTo(200);
        assertThat(me.body.get("status").asString()).isEqualTo("ACTIVE");
        assertThat(me.body.get("emailVerified").asBoolean()).isTrue();
    }

    @Test
    void registrationRejectsDuplicatesWeakPasswordsAndMissingTerms() throws Exception {
        String email = email();
        assertThat(register(email).status).isEqualTo(201);
        Res duplicate = register(email.toUpperCase());
        assertThat(duplicate.status).isEqualTo(409);
        assertThat(duplicate.code()).isEqualTo("EMAIL_ALREADY_REGISTERED");

        Res weak = post("/api/v1/auth/register", Map.of("fullName", "A", "email", email(), "password", "password",
                "acceptTerms", true), null, null);
        assertThat(weak.status).isEqualTo(400);
        assertThat(weak.body.get("fieldErrors").get(0).get("code").asString()).isEqualTo("PASSWORD_POLICY");

        Res noTerms = post("/api/v1/auth/register", Map.of("fullName", "A", "email", email(), "password", PASSWORD,
                "acceptTerms", false), null, null);
        assertThat(noTerms.status).isEqualTo(400);
        assertThat(noTerms.body.get("fieldErrors").get(0).get("field").asString()).isEqualTo("acceptTerms");
    }

    @Test
    void resendAndResetRequestsDoNotRevealWhetherAnAccountExists() throws Exception {
        for (String path : List.of("/api/v1/auth/verify-email/resend", "/api/v1/auth/password-reset/request")) {
            Res unknown = post(path, Map.of("email", "nobody-" + SEQ.incrementAndGet() + "@evshare.test"), null, null);
            String known = registeredEmail();
            Res existing = post(path, Map.of("email", known), null, null);
            assertThat(unknown.status).isEqualTo(202);
            assertThat(existing.status).isEqualTo(202);
            assertThat(unknown.raw).isEqualTo(existing.raw).isEmpty();
        }
    }

    // ------------------------------------------------------------ login and lockout

    @Test
    void wrongPasswordAndUnknownEmailGetTheSameGenericError() throws Exception {
        String email = registeredEmail();
        Res wrong = post("/api/v1/auth/login", Map.of("email", email, "password", "Wrong-2026"), null, ORIGIN);
        Res unknown = post("/api/v1/auth/login", Map.of("email", "x" + email, "password", "Wrong-2026"), null, ORIGIN);
        assertThat(wrong.status).isEqualTo(401);
        assertThat(unknown.status).isEqualTo(401);
        assertThat(wrong.code()).isEqualTo("INVALID_CREDENTIALS");
        assertThat(wrong.body.get("message").asString()).isEqualTo(unknown.body.get("message").asString());
    }

    @Test
    void fiveFailedLoginsLockTheAccountFor15Minutes() throws Exception {
        String email = registeredEmail();
        for (int i = 1; i <= 4; i++) {
            assertThat(post("/api/v1/auth/login", Map.of("email", email, "password", "Wrong-2026"), null, ORIGIN).code())
                    .isEqualTo("INVALID_CREDENTIALS");
        }
        Res fifth = post("/api/v1/auth/login", Map.of("email", email, "password", "Wrong-2026"), null, ORIGIN);
        assertThat(fifth.status).isEqualTo(423);
        assertThat(fifth.code()).isEqualTo("LOGIN_LOCKED");
        assertThat(fifth.body.get("details").get("retryAfterSeconds").asLong()).isBetween(890L, 900L);

        Res correctWhileLocked = post("/api/v1/auth/login", Map.of("email", email, "password", PASSWORD), null, ORIGIN);
        assertThat(correctWhileLocked.status).isEqualTo(423);

        jdbc.update("UPDATE users SET login_locked_until = NOW(6) - INTERVAL 1 SECOND WHERE email = ?", email);
        assertThat(login(email, PASSWORD).status).isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT failed_login_count FROM users WHERE email = ?", Integer.class, email))
                .isZero();
    }

    // ------------------------------------------------------------ refresh rotation and logout

    @Test
    void refreshRotatesTheCookieAndReuseRevokesTheWholeSession() throws Exception {
        String email = registeredEmail();
        Session first = login(email, PASSWORD);
        assertThat(first.setCookie).contains("HttpOnly", "Secure", "SameSite=Strict", "Path=/api/v1/auth",
                "Max-Age=1209600");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM refresh_tokens WHERE token_hash = ?", Integer.class,
                first.refreshToken)).as("raw token must not be stored").isZero();

        Res refreshed = refresh(first.refreshToken);
        assertThat(refreshed.status).isEqualTo(200);
        String second = cookieValue(refreshed.setCookie);
        assertThat(second).isNotEqualTo(first.refreshToken);
        String newAccess = refreshed.body.get("accessToken").asString();
        assertThat(get("/api/v1/me", newAccess).status).isEqualTo(200);

        // The old cookie is replayed (e.g. stolen): the session is revoked for everyone.
        Res replay = refresh(first.refreshToken);
        assertThat(replay.status).isEqualTo(401);
        assertThat(replay.setCookie).contains("Max-Age=0");
        assertThat(refresh(second).status).isEqualTo(401);
        assertThat(get("/api/v1/me", newAccess).status).isEqualTo(401);
        assertThat(jdbc.queryForObject("SELECT revoke_reason FROM auth_sessions s JOIN users u ON u.id = s.user_id "
                + "WHERE u.email = ?", String.class, email)).isEqualTo("REUSE_DETECTED");
    }

    @Test
    void logoutRevokesTheSessionImmediately() throws Exception {
        String email = registeredEmail();
        Session phone = login(email, PASSWORD);
        Session laptop = login(email, PASSWORD);

        Res logout = send("POST", "/api/v1/auth/logout", null, phone.accessToken, phone.refreshToken, ORIGIN);
        assertThat(logout.status).isEqualTo(204);
        assertThat(logout.setCookie).contains("evs_refresh=", "Max-Age=0");
        assertThat(get("/api/v1/me", phone.accessToken).status).isEqualTo(401);
        assertThat(refresh(phone.refreshToken).status).isEqualTo(401);
        // Other devices stay logged in.
        assertThat(get("/api/v1/me", laptop.accessToken).status).isEqualTo(200);
        // Logout is idempotent.
        assertThat(send("POST", "/api/v1/auth/logout", null, null, phone.refreshToken, ORIGIN).status).isEqualTo(204);
    }

    @Test
    void logoutAllEndsEverySession() throws Exception {
        String email = registeredEmail();
        Session a = login(email, PASSWORD);
        Session b = login(email, PASSWORD);
        assertThat(send("POST", "/api/v1/auth/logout-all", null, a.accessToken, null, ORIGIN).status).isEqualTo(204);
        assertThat(get("/api/v1/me", a.accessToken).status).isEqualTo(401);
        assertThat(get("/api/v1/me", b.accessToken).status).isEqualTo(401);
        assertThat(refresh(b.refreshToken).status).isEqualTo(401);
    }

    @Test
    void cookieEndpointsRejectCrossSiteOrigins() throws Exception {
        Session session = login(registeredEmail(), PASSWORD);
        Res forged = send("POST", "/api/v1/auth/refresh", null, null, session.refreshToken, "https://evil.example.org");
        assertThat(forged.status).isEqualTo(403);
        assertThat(forged.code()).isEqualTo("ORIGIN_NOT_ALLOWED");
        assertThat(refresh(session.refreshToken).status).as("token still valid").isEqualTo(200);
    }

    // ------------------------------------------------------------ passwords

    @Test
    void passwordResetChangesThePasswordAndEndsAllSessions() throws Exception {
        String email = registeredEmail();
        Session session = login(email, PASSWORD);
        assertThat(post("/api/v1/auth/password-reset/request", Map.of("email", email), null, null).status)
                .isEqualTo(202);
        String token = resetToken(email);

        Res weak = post("/api/v1/auth/password-reset/confirm", Map.of("token", token, "newPassword", "short"), null,
                null);
        assertThat(weak.status).isEqualTo(400);
        Res done = post("/api/v1/auth/password-reset/confirm", Map.of("token", token, "newPassword", "New-Pass-2027"),
                null, null);
        assertThat(done.status).isEqualTo(204);

        assertThat(get("/api/v1/me", session.accessToken).status).isEqualTo(401);
        assertThat(refresh(session.refreshToken).status).isEqualTo(401);
        assertThat(post("/api/v1/auth/login", Map.of("email", email, "password", PASSWORD), null, ORIGIN).status)
                .isEqualTo(401);
        assertThat(login(email, "New-Pass-2027").status).isEqualTo(200);
        assertThat(post("/api/v1/auth/password-reset/confirm", Map.of("token", token, "newPassword", "Other-Pass-2028"),
                null, null).code()).isEqualTo("INVALID_OR_EXPIRED_TOKEN");
    }

    @Test
    void changePasswordKeepsThisSessionAndLogsOutOthers() throws Exception {
        String email = registeredEmail();
        Session current = login(email, PASSWORD);
        Session other = login(email, PASSWORD);

        Res wrongCurrent = send("POST", "/api/v1/me/password",
                Map.of("currentPassword", "Wrong-2026", "newPassword", "New-Pass-2027"), current.accessToken, null, null);
        assertThat(wrongCurrent.status).isEqualTo(400);
        assertThat(wrongCurrent.body.get("fieldErrors").get(0).get("field").asString()).isEqualTo("currentPassword");

        Res changed = send("POST", "/api/v1/me/password",
                Map.of("currentPassword", PASSWORD, "newPassword", "New-Pass-2027"), current.accessToken, null, null);
        assertThat(changed.status).isEqualTo(200);
        String fresh = changed.body.get("accessToken").asString();
        assertThat(get("/api/v1/me", fresh).status).isEqualTo(200);
        assertThat(get("/api/v1/me", current.accessToken).status).as("old access token").isEqualTo(401);
        assertThat(refresh(current.refreshToken).status).as("this session continues").isEqualTo(200);
        assertThat(get("/api/v1/me", other.accessToken).status).isEqualTo(401);
        assertThat(refresh(other.refreshToken).status).isEqualTo(401);
    }

    // ------------------------------------------------------------ roles and account status

    @Test
    void oneAccountCanBeDriverAndHostAndRolesAreEnforced() throws Exception {
        String email = registeredEmail();
        Session driver = login(email, PASSWORD);
        assertThat(get("/api/v1/host/chargers", driver.accessToken).status).isEqualTo(403);
        assertThat(get("/api/v1/admin/users", driver.accessToken).status).isEqualTo(403);

        grant(email, "HOST");
        // Roles are read per request: the same token now carries both capabilities.
        Res me = get("/api/v1/me", driver.accessToken);
        assertThat(texts(me.body.get("roles"))).containsExactly("DRIVER", "HOST");
        Res hostOnly = get("/api/v1/host/chargers", driver.accessToken);
        assertThat(hostOnly.code()).as("passes ROLE_HOST; no host profile yet").isEqualTo("HOST_NOT_VERIFIED");
        assertThat(get("/api/v1/admin/users", driver.accessToken).status).isEqualTo(403);
        assertThat(get("/api/v1/me", null).status).isEqualTo(401);
    }

    @Test
    void adminDeactivationEndsSessionsAndBlocksLoginUntilReactivated() throws Exception {
        String adminEmail = registeredEmail();
        grant(adminEmail, "ADMIN");
        Session admin = login(adminEmail, PASSWORD);
        String userEmail = registeredEmail();
        Session user = login(userEmail, PASSWORD);
        long userId = jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, userEmail);
        long adminId = jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, adminEmail);

        assertThat(send("POST", "/api/v1/admin/users/" + adminId + "/deactivate", Map.of("reason", "x"),
                user.accessToken, null, null).status).as("non-admin").isEqualTo(403);
        assertThat(send("POST", "/api/v1/admin/users/" + adminId + "/deactivate", Map.of("reason", "x"),
                admin.accessToken, null, null).code()).isEqualTo("SELF_ACTION_NOT_ALLOWED");

        Res deactivated = send("POST", "/api/v1/admin/users/" + userId + "/deactivate",
                Map.of("reason", "Reported fraud"), admin.accessToken, null, null);
        assertThat(deactivated.status).isEqualTo(200);
        assertThat(deactivated.body.get("status").asString()).isEqualTo("SUSPENDED");
        Res blocked = get("/api/v1/me", user.accessToken);
        assertThat(blocked.status).isEqualTo(403);
        assertThat(blocked.code()).isEqualTo("ACCOUNT_SUSPENDED");
        assertThat(refresh(user.refreshToken).status).isEqualTo(401);
        Res login = post("/api/v1/auth/login", Map.of("email", userEmail, "password", PASSWORD), null, ORIGIN);
        assertThat(login.status).isEqualTo(403);
        assertThat(login.code()).isEqualTo("ACCOUNT_SUSPENDED");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM admin_audit_logs WHERE action = 'USER_SUSPENDED' "
                + "AND target_id = ? AND actor_user_id = ?", Integer.class, userId, adminId)).isEqualTo(1);

        Res activated = send("POST", "/api/v1/admin/users/" + userId + "/activate", Map.of("reason", "Cleared"),
                admin.accessToken, null, null);
        assertThat(activated.status).isEqualTo(200);
        assertThat(activated.body.get("status").asString()).isEqualTo("PENDING_VERIFICATION");
        assertThat(login(userEmail, PASSWORD).status).isEqualTo(200);
    }

    @Test
    void cleanupJobRemovesExpiredTokensAndEndedSessions() throws Exception {
        String email = registeredEmail();
        login(email, PASSWORD);
        long userId = jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
        jdbc.update("INSERT INTO auth_sessions (user_id, last_used_at, created_at) "
                + "VALUES (?, NOW(6) - INTERVAL 60 DAY, NOW(6) - INTERVAL 60 DAY)", userId);
        long oldSession = jdbc.queryForObject("SELECT MAX(id) FROM auth_sessions", Long.class);
        jdbc.update("INSERT INTO refresh_tokens (session_id, token_hash, expires_at, created_at) "
                + "VALUES (?, ?, NOW(6) - INTERVAL 40 DAY, NOW(6) - INTERVAL 54 DAY)", oldSession,
                SecureTokens.hash("old"));

        cleanupJob.run();

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM auth_sessions WHERE id = ?", Integer.class, oldSession))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM refresh_tokens WHERE token_hash = ?", Integer.class,
                SecureTokens.hash("old"))).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM auth_sessions WHERE user_id = ?", Integer.class, userId))
                .as("current session kept").isEqualTo(1);
    }

    // ------------------------------------------------------------ helpers

    record Res(int status, JsonNode body, String raw, String setCookie) {
        String code() {
            return body == null || body.get("code") == null ? null : body.get("code").asString();
        }
    }

    record Session(int status, JsonNode body, String accessToken, String refreshToken, String setCookie) {
    }

    private static String email() {
        return "user" + SEQ.incrementAndGet() + "-" + System.nanoTime() + "@evshare.test";
    }

    private String registeredEmail() throws Exception {
        String email = email();
        assertThat(register(email).status).isEqualTo(201);
        return email;
    }

    private Res register(String email) throws Exception {
        return post("/api/v1/auth/register", Map.of("fullName", "Test User", "email", email, "password", PASSWORD,
                "acceptTerms", true), null, null);
    }

    private Session login(String email, String password) throws Exception {
        Res res = post("/api/v1/auth/login", Map.of("email", email, "password", password), null, ORIGIN);
        assertThat(res.status).as(res.raw).isEqualTo(200);
        return new Session(res.status, res.body, res.body.get("accessToken").asString(), cookieValue(res.setCookie),
                res.setCookie);
    }

    private Res refresh(String refreshToken) throws Exception {
        return send("POST", "/api/v1/auth/refresh", null, null, refreshToken, ORIGIN);
    }

    private void grant(String email, String role) {
        jdbc.update("INSERT INTO user_roles (user_id, role_id) SELECT u.id, r.id FROM users u, roles r "
                + "WHERE u.email = ? AND r.code = ?", email, role);
    }

    private String verificationToken(String email) {
        ArgumentCaptor<String> link = ArgumentCaptor.forClass(String.class);
        verify(emailSender, atLeastOnce()).sendEmailVerification(eq(email), link.capture());
        return tokenOf(link.getValue(), "/verify-email#token=");
    }

    private String resetToken(String email) {
        ArgumentCaptor<String> link = ArgumentCaptor.forClass(String.class);
        verify(emailSender, atLeastOnce()).sendPasswordReset(eq(email), link.capture());
        return tokenOf(link.getValue(), "/reset-password#token=");
    }

    private static String tokenOf(String link, String marker) {
        assertThat(link).startsWith("http://localhost:5173" + marker);
        return link.substring(link.indexOf(marker) + marker.length());
    }

    private static String cookieValue(String setCookie) {
        assertThat(setCookie).startsWith("evs_refresh=");
        return setCookie.substring("evs_refresh=".length(), setCookie.indexOf(';'));
    }

    private static List<String> texts(JsonNode array) {
        return array.valueStream().map(JsonNode::asString).toList();
    }

    private Res get(String path, String accessToken) throws Exception {
        return send("GET", path, null, accessToken, null, null);
    }

    private Res post(String path, Object body, String accessToken, String origin) throws Exception {
        return send("POST", path, body, accessToken, null, origin);
    }

    private Res send(String method, String path, Object body, String accessToken, String refreshCookie, String origin)
            throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)))
                .header("Content-Type", "application/json");
        if (accessToken != null) {
            builder.header("Authorization", "Bearer " + accessToken);
        }
        if (refreshCookie != null) {
            builder.header("Cookie", "evs_refresh=" + refreshCookie);
        }
        if (origin != null) {
            builder.header("Origin", origin);
        }
        HttpResponse<String> response = client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        String raw = response.body();
        JsonNode node = raw == null || raw.isBlank() ? null : json.readTree(raw);
        return new Res(response.statusCode(), node, raw == null ? "" : raw,
                response.headers().firstValue("Set-Cookie").orElse(null));
    }
}
