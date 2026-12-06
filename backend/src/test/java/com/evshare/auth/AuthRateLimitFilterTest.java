package com.evshare.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.evshare.common.error.ErrorResponseFactory;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.json.JsonMapper;

class AuthRateLimitFilterTest {

    final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-06T10:00:10Z"));
    final Clock clock = new Clock() {
        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now.get();
        }
    };
    final AuthRateLimitFilter filter = new AuthRateLimitFilter(AuthTestData.properties(3),
            new ErrorResponseFactory(clock), JsonMapper.builder().findAndAddModules().build(), clock);

    @Test
    void allowsTheLimitThenAnswers429WithRetryAfter() throws Exception {
        for (int i = 0; i < 3; i++) {
            assertThat(call("POST", "/api/v1/auth/login", "10.0.0.1").getStatus()).isEqualTo(200);
        }
        MockHttpServletResponse blocked = call("POST", "/api/v1/auth/login", "10.0.0.1");
        assertThat(blocked.getStatus()).isEqualTo(429);
        assertThat(blocked.getHeader("Retry-After")).isEqualTo("50");
        assertThat(blocked.getContentAsString()).contains("\"code\":\"RATE_LIMITED\"");
    }

    @Test
    void countsPerClientAndResetsEachMinute() throws Exception {
        for (int i = 0; i < 3; i++) {
            call("POST", "/api/v1/auth/password-reset/request", "10.0.0.1");
        }
        assertThat(call("POST", "/api/v1/auth/register", "10.0.0.2").getStatus()).isEqualTo(200);
        assertThat(call("POST", "/api/v1/auth/register", "10.0.0.1").getStatus()).isEqualTo(429);
        now.set(now.get().plus(Duration.ofMinutes(1)));
        assertThat(call("POST", "/api/v1/auth/register", "10.0.0.1").getStatus()).isEqualTo(200);
    }

    @Test
    void doesNotLimitOtherEndpoints() throws Exception {
        for (int i = 0; i < 10; i++) {
            assertThat(call("POST", "/api/v1/auth/refresh", "10.0.0.1").getStatus()).isEqualTo(200);
            assertThat(call("GET", "/api/v1/me", "10.0.0.1").getStatus()).isEqualTo(200);
        }
    }

    private MockHttpServletResponse call(String method, String path, String ip) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        request.setRemoteAddr(ip);
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response;
    }
}
