package com.evshare.auth;

import com.evshare.user.User;
import java.time.Clock;
import java.time.Instant;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

/**
 * Issues short-lived access tokens. Claims: {@code sub} user id, {@code sid} session id,
 * {@code tv} token version, {@code iss}, {@code iat}, {@code exp}. No roles: they are loaded
 * from the database on every request so changes apply immediately (docs/architecture.md §5.3).
 */
@Service
class AccessTokenService {

    static final String CLAIM_SESSION = "sid";
    static final String CLAIM_TOKEN_VERSION = "tv";

    private final JwtEncoder encoder;
    private final AuthProperties properties;
    private final Clock clock;

    AccessTokenService(JwtEncoder encoder, AuthProperties properties, Clock clock) {
        this.encoder = encoder;
        this.properties = properties;
        this.clock = clock;
    }

    IssuedAccessToken issue(User user, long sessionId) {
        Instant now = Instant.now(clock);
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(properties.jwtIssuer())
                .subject(Long.toString(user.getId()))
                .issuedAt(now)
                .expiresAt(now.plus(properties.accessTokenTtl()))
                .claim(CLAIM_SESSION, sessionId)
                .claim(CLAIM_TOKEN_VERSION, user.getTokenVersion())
                .build();
        String value = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
                .getTokenValue();
        return new IssuedAccessToken(value, properties.accessTokenTtl().toSeconds());
    }

    record IssuedAccessToken(String value, long expiresInSeconds) {
    }
}
