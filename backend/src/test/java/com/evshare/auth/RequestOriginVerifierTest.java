package com.evshare.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.evshare.common.config.AppProperties;
import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class RequestOriginVerifierTest {

    final RequestOriginVerifier verifier = new RequestOriginVerifier(new AppProperties("https://evshare.example.in/app",
            "INR", ZoneId.of("Asia/Kolkata"), new AppProperties.Cors(List.of("https://admin.example.in"), 3600)));

    @Test
    void acceptsAppOriginAndCorsOrigins() {
        assertThatCode(() -> verifier.verify(request("https://evshare.example.in", null))).doesNotThrowAnyException();
        assertThatCode(() -> verifier.verify(request("https://EVSHARE.example.in:443", null)))
                .doesNotThrowAnyException();
        assertThatCode(() -> verifier.verify(request("https://admin.example.in", null))).doesNotThrowAnyException();
    }

    @Test
    void rejectsForeignAndNullOrigins() {
        for (String origin : List.of("https://evil.example.org", "http://evshare.example.in", "null",
                "https://evshare.example.in.evil.org")) {
            assertThatThrownBy(() -> verifier.verify(request(origin, null))).as(origin)
                    .isInstanceOfSatisfying(ApiException.class,
                            e -> assertThat(e.code()).isEqualTo(ErrorCode.ORIGIN_NOT_ALLOWED));
        }
    }

    @Test
    void fallsBackToRefererWhenOriginIsMissing() {
        assertThatCode(() -> verifier.verify(request(null, "https://evshare.example.in/login?x=1")))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> verifier.verify(request(null, "https://evil.example.org/page")))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void acceptsNonBrowserClientsWithoutOriginOrReferer() {
        assertThatCode(() -> verifier.verify(request(null, null))).doesNotThrowAnyException();
    }

    @Test
    void normalisesOrigins() {
        assertThat(RequestOriginVerifier.originOf("HTTP://LocalHost:80/x")).isEqualTo("http://localhost");
        assertThat(RequestOriginVerifier.originOf("http://localhost:5173")).isEqualTo("http://localhost:5173");
        assertThat(RequestOriginVerifier.originOf("not a url")).isNull();
    }

    private static MockHttpServletRequest request(String origin, String referer) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/auth/refresh");
        if (origin != null) {
            request.addHeader("Origin", origin);
        }
        if (referer != null) {
            request.addHeader("Referer", referer);
        }
        return request;
    }
}
