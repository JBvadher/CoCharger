package com.evshare.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.evshare.common.error.ErrorCode;
import com.evshare.security.SecurityErrorHandlersTestAccess;
import com.evshare.user.User;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;

class AccessTokenServiceTest {

    static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");

    final AuthProperties properties = AuthTestData.properties();
    final JwtConfig config = new JwtConfig(properties);

    @Test
    void issuesHs256TokenWithUserSessionAndVersionButNoRoles() {
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        AccessTokenService service = new AccessTokenService(config.jwtEncoder(), properties, clock);
        AccessTokenService.IssuedAccessToken token = service.issue(user(42L, 3), 7L);

        assertThat(token.expiresInSeconds()).isEqualTo(900);
        Jwt jwt = config.jwtDecoder(properties, clock).decode(token.value());
        assertThat(jwt.getHeaders()).containsEntry("alg", "HS256");
        assertThat(jwt.getSubject()).isEqualTo("42");
        assertThat(jwt.getClaimAsString("iss")).isEqualTo("evshare");
        assertThat(((Number) jwt.getClaim("sid")).longValue()).isEqualTo(7L);
        assertThat(((Number) jwt.getClaim("tv")).intValue()).isEqualTo(3);
        assertThat(jwt.getExpiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(15)));
        assertThat(jwt.getClaims()).doesNotContainKeys("roles", "scope", "authorities", "email");
    }

    @Test
    void expiredTokenIsRejectedAndMappedToTokenExpired() {
        AccessTokenService service = new AccessTokenService(config.jwtEncoder(), properties,
                Clock.fixed(NOW, ZoneOffset.UTC));
        String value = service.issue(user(1L, 0), 1L).value();
        JwtDecoder later = config.jwtDecoder(properties, Clock.fixed(NOW.plus(Duration.ofMinutes(16)), ZoneOffset.UTC));

        assertThatThrownBy(() -> later.decode(value)).isInstanceOfSatisfying(JwtValidationException.class,
                e -> assertThat(SecurityErrorHandlersTestAccess.codeFor(new InvalidBearerTokenException("x", e)))
                        .isEqualTo(ErrorCode.TOKEN_EXPIRED));
    }

    @Test
    void tokenSignedWithAnotherKeyIsRejected() {
        AuthProperties other = new AuthProperties(Base64.getEncoder().encodeToString(new byte[32]), false, "evshare",
                properties.accessTokenTtl(), properties.refreshTokenTtl(), properties.emailVerificationTtl(),
                properties.passwordResetTtl(), 5, "evs_refresh", true, 10, false, null, "v", "v");
        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        String forged = new AccessTokenService(new JwtConfig(other).jwtEncoder(), other, clock).issue(user(1L, 0), 1L)
                .value();
        assertThatThrownBy(() -> config.jwtDecoder(properties, clock).decode(forged)).isInstanceOf(JwtException.class);
    }

    @Test
    void secretMustBePresentBase64AndLongEnough() {
        assertThatThrownBy(() -> JwtConfig.resolveKeyBytes(withSecret(null, false)))
                .hasMessageContaining("JWT_SECRET is required");
        assertThatThrownBy(() -> JwtConfig.resolveKeyBytes(withSecret("not base64!", false)))
                .hasMessageContaining("base64");
        assertThatThrownBy(() -> JwtConfig.resolveKeyBytes(withSecret(Base64.getEncoder().encodeToString(new byte[31]),
                false))).hasMessageContaining("at least 32 bytes");
        assertThat(JwtConfig.resolveKeyBytes(withSecret("", true))).hasSize(32);
    }

    private AuthProperties withSecret(String secret, boolean ephemeral) {
        return new AuthProperties(secret, ephemeral, "evshare", properties.accessTokenTtl(),
                properties.refreshTokenTtl(), properties.emailVerificationTtl(), properties.passwordResetTtl(), 5,
                "evs_refresh", true, 10, false, null, "v", "v");
    }

    static User user(long id, int tokenVersion) {
        User user = mock(User.class);
        when(user.getId()).thenReturn(id);
        when(user.getTokenVersion()).thenReturn(tokenVersion);
        return user;
    }
}
