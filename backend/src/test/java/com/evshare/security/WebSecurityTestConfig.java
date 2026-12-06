package com.evshare.security;

import com.evshare.auth.AuthProperties;
import com.evshare.common.config.AppProperties;
import com.evshare.common.config.ClockConfig;
import com.evshare.common.error.ErrorResponseFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * The production {@link SecurityConfig} for {@code @WebMvcTest} slices that do not test token
 * authentication: every bearer token is rejected, so tests authenticate with
 * {@code @WithMockUser}. Token handling itself is covered by the auth module's tests.
 */
@TestConfiguration
@Import({SecurityConfig.class, SecurityErrorHandlers.class, ErrorResponseFactory.class, ClockConfig.class})
@EnableConfigurationProperties({AppProperties.class, AuthProperties.class})
public class WebSecurityTestConfig {

    @Bean
    JwtDecoder rejectingJwtDecoder() {
        return token -> {
            throw new BadJwtException("Tokens are not accepted in this test");
        };
    }

    @Bean
    AccessTokenAuthenticator passThroughAuthenticator() {
        return JwtAuthenticationToken::new;
    }
}
