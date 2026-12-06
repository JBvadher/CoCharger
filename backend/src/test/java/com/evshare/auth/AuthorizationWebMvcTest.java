package com.evshare.auth;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.evshare.common.config.AppProperties;
import com.evshare.common.config.ClockConfig;
import com.evshare.common.error.ErrorResponseFactory;
import com.evshare.common.web.RequestIdFilter;
import com.evshare.security.SecurityConfig;
import com.evshare.security.SecurityErrorHandlers;
import com.evshare.user.RoleCode;
import com.evshare.user.User;
import com.evshare.user.UserAccountService;
import com.evshare.user.UserStatus;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Security layer with real JWTs: unauthenticated access, expired/forged/revoked tokens and
 * role restrictions for DRIVER, HOST (same account as DRIVER) and ADMIN. Services are mocked;
 * the full flow against MySQL is in {@code AuthFlowIT}.
 */
@WebMvcTest(controllers = {MeController.class, AdminAccountController.class, AuthController.class},
        properties = {"app.auth.jwt-secret=" + AuthTestData.SECRET, "app.auth.cookie-secure=true"})
@Import({SecurityConfig.class, SecurityErrorHandlers.class, ErrorResponseFactory.class, ClockConfig.class,
        RequestIdFilter.class, JwtConfig.class, AccessTokenService.class, DatabaseAccessTokenAuthenticator.class,
        RefreshCookies.class, RequestOriginVerifier.class})
@EnableConfigurationProperties({AppProperties.class, AuthProperties.class})
class AuthorizationWebMvcTest {

    static final long DRIVER = 10;
    static final long HOST = 11;
    static final long ADMIN = 12;
    static final long SUSPENDED = 13;

    @Autowired
    MockMvc mvc;

    @Autowired
    AccessTokenService tokens;

    @Autowired
    JwtEncoder encoder;

    @Autowired
    AuthProperties properties;

    @MockitoBean
    UserAccountService users;

    @MockitoBean
    AuthSessionService sessions;

    @MockitoBean
    AuthService authService;

    @MockitoBean
    AccountStatusService accountStatus;

    @MockitoBean
    EmailVerificationService emailVerification;

    @MockitoBean
    PasswordResetService passwordReset;

    @BeforeEach
    void setUp() {
        account(DRIVER, UserStatus.ACTIVE, 0, RoleCode.DRIVER);
        account(HOST, UserStatus.ACTIVE, 0, RoleCode.DRIVER, RoleCode.HOST);
        account(ADMIN, UserStatus.ACTIVE, 0, RoleCode.DRIVER, RoleCode.ADMIN);
        account(SUSPENDED, UserStatus.SUSPENDED, 1, RoleCode.DRIVER);
        when(sessions.isActive(anyLong(), anyLong())).thenReturn(true);
        when(accountStatus.deactivate(any(), anyLong(), anyString(), any()))
                .thenReturn(new AccountResponse(DRIVER, "u10@x.in", UserStatus.SUSPENDED, true,
                        Set.of(RoleCode.DRIVER)));
    }

    // ------------------------------------------------------------ unauthenticated

    @Test
    void protectedEndpointsRequireAToken() throws Exception {
        for (MockHttpServletRequestBuilder request : new MockHttpServletRequestBuilder[] {
                get("/api/v1/me"), post("/api/v1/auth/logout-all"), get("/api/v1/bookings"),
                get("/api/v1/host/chargers"), adminDeactivate()}) {
            mvc.perform(request)
                    .andExpect(status().isUnauthorized())
                    .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                    .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                    .andExpect(jsonPath("$.requestId").exists());
        }
    }

    @Test
    void malformedAndForgedTokensAreRejected() throws Exception {
        mvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        String valid = token(DRIVER, 0, 1);
        String tampered = valid.substring(0, valid.length() - 2) + (valid.endsWith("AA") ? "BB" : "AA");
        mvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + tampered))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    void expiredTokenReturnsTokenExpiredSoTheClientRefreshes() throws Exception {
        Instant past = Instant.now().minus(Duration.ofMinutes(20));
        AccessTokenService old = new AccessTokenService(encoder, properties, Clock.fixed(past, ZoneOffset.UTC));
        mvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + old.issue(user(DRIVER), 1).value()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("TOKEN_EXPIRED"));
    }

    @Test
    void revokedTokensAreRejected() throws Exception {
        // token version changed (password change/reset, logout-all)
        mvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token(DRIVER, 5, 1)))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        // session logged out
        when(sessions.isActive(2, DRIVER)).thenReturn(false);
        mvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token(DRIVER, 0, 2)))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        // account deactivated
        mvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token(SUSPENDED, 1, 1)))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ACCOUNT_SUSPENDED"));
    }

    // ------------------------------------------------------------ roles

    @Test
    void driverCanReadOwnAccountButNotAdminOrHostAreas() throws Exception {
        String driver = token(DRIVER, 0, 1);
        mvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + driver))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(DRIVER))
                .andExpect(jsonPath("$.roles[0]").value("DRIVER"))
                .andExpect(jsonPath("$.roles.length()").value(1));
        mvc.perform(adminDeactivate().header(HttpHeaders.AUTHORIZATION, "Bearer " + driver))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mvc.perform(get("/api/v1/host/chargers").header(HttpHeaders.AUTHORIZATION, "Bearer " + driver))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @Test
    void oneAccountHoldsDriverAndHostCapabilities() throws Exception {
        String host = token(HOST, 0, 1);
        mvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + host))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles[0]").value("DRIVER"))
                .andExpect(jsonPath("$.roles[1]").value("HOST"));
        // Passes the ROLE_HOST rule; no host endpoints exist yet, so the request ends in 404, not 403.
        mvc.perform(get("/api/v1/host/chargers").header(HttpHeaders.AUTHORIZATION, "Bearer " + host))
                .andExpect(status().isNotFound());
        mvc.perform(adminDeactivate().header(HttpHeaders.AUTHORIZATION, "Bearer " + host))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanUseAdminEndpoints() throws Exception {
        mvc.perform(adminDeactivate().header(HttpHeaders.AUTHORIZATION, "Bearer " + token(ADMIN, 0, 1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUSPENDED"));
    }

    // ------------------------------------------------------------ public auth endpoints, cookie, CSRF

    @Test
    void loginIsPublicAndSetsAHardenedRefreshCookie() throws Exception {
        when(authService.login(any(), any(), any())).thenReturn(new AuthService.LoginResult(
                new AuthTokenResponse("jwt", "Bearer", 900,
                        new AccountResponse(DRIVER, "u10@x.in", UserStatus.ACTIVE, true, Set.of(RoleCode.DRIVER))),
                "raw-refresh-token"));
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .header(HttpHeaders.ORIGIN, "http://localhost:5173")
                        .content("{\"email\":\"u10@x.in\",\"password\":\"secret-123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").value("jwt"))
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("evs_refresh=raw-refresh-token")))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("HttpOnly")))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Secure")))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("SameSite=Strict")))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Path=/api/v1/auth")));
    }

    @Test
    void staleAccessTokenDoesNotBreakPublicAuthEndpoints() throws Exception {
        Instant past = Instant.now().minus(Duration.ofMinutes(20));
        String expired = new AccessTokenService(encoder, properties, Clock.fixed(past, ZoneOffset.UTC))
                .issue(user(DRIVER), 1).value();
        mvc.perform(post("/api/v1/auth/logout").header(HttpHeaders.AUTHORIZATION, "Bearer " + expired))
                .andExpect(status().isNoContent());
        mvc.perform(post("/api/v1/auth/logout-all").header(HttpHeaders.AUTHORIZATION, "Bearer " + expired))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("TOKEN_EXPIRED"));
    }

    @Test
    void cookieEndpointsRejectForeignOrigins() throws Exception {
        mvc.perform(post("/api/v1/auth/refresh").header(HttpHeaders.ORIGIN, "https://evil.example.org"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ORIGIN_NOT_ALLOWED"));
        mvc.perform(post("/api/v1/auth/login").header(HttpHeaders.ORIGIN, "https://evil.example.org")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"a@b.in\",\"password\":\"x\"}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ORIGIN_NOT_ALLOWED"));
    }

    @Test
    void failedRefreshClearsTheCookie() throws Exception {
        when(authService.refresh(eq("stolen")))
                .thenThrow(new com.evshare.common.error.ApiException(com.evshare.common.error.ErrorCode.UNAUTHENTICATED,
                        AuthSessionService.SESSION_ENDED));
        mvc.perform(post("/api/v1/auth/refresh").cookie(new jakarta.servlet.http.Cookie("evs_refresh", "stolen")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"))
                .andExpect(header().string(HttpHeaders.SET_COOKIE, containsString("Max-Age=0")));
    }

    @Test
    void registrationValidatesInput() throws Exception {
        mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"\",\"email\":\"not-an-email\",\"password\":\"x\",\"acceptTerms\":false}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors.length()").value(3));
    }

    // ------------------------------------------------------------ helpers

    private static MockHttpServletRequestBuilder adminDeactivate() {
        return post("/api/v1/admin/users/" + DRIVER + "/deactivate").contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"test\"}");
    }

    private String token(long userId, int tokenVersion, long sessionId) {
        User user = user(userId);
        when(user.getTokenVersion()).thenReturn(tokenVersion);
        return tokens.issue(user, sessionId).value();
    }

    private static User user(long id) {
        User user = mock(User.class);
        when(user.getId()).thenReturn(id);
        return user;
    }

    private void account(long id, UserStatus status, int tokenVersion, RoleCode... roles) {
        User user = mock(User.class);
        when(user.getId()).thenReturn(id);
        when(user.getEmail()).thenReturn("u" + id + "@x.in");
        when(user.getStatus()).thenReturn(status);
        when(user.isEmailVerified()).thenReturn(true);
        when(user.getTokenVersion()).thenReturn(tokenVersion);
        when(users.findById(id)).thenReturn(Optional.of(user));
        EnumSet<RoleCode> set = EnumSet.noneOf(RoleCode.class);
        set.addAll(java.util.List.of(roles));
        when(users.rolesOf(id)).thenReturn(set);
    }

}
