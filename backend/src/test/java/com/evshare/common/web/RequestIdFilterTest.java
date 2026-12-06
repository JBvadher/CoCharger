package com.evshare.common.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.MDC;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

@ExtendWith(OutputCaptureExtension.class)
class RequestIdFilterTest {

    @Test
    void setsHeaderAndMdcAndLogsRequestWithoutQueryString(CapturedOutput output) throws Exception {
        var request = new MockHttpServletRequest("GET", "/api/v1/things");
        request.setQueryString("email=someone@example.com");
        request.addHeader(RequestIdFilter.HEADER, "req-42");
        var response = new MockHttpServletResponse();
        String[] mdcDuringRequest = new String[1];
        var chain = new MockFilterChain() {
            @Override
            public void doFilter(jakarta.servlet.ServletRequest req, jakarta.servlet.ServletResponse res) {
                mdcDuringRequest[0] = MDC.get(RequestIdFilter.MDC_KEY);
                ((MockHttpServletResponse) res).setStatus(204);
            }
        };

        new RequestIdFilter().doFilter(request, response, chain);

        assertThat(response.getHeader(RequestIdFilter.HEADER)).isEqualTo("req-42");
        assertThat(mdcDuringRequest[0]).isEqualTo("req-42");
        assertThat(MDC.get(RequestIdFilter.MDC_KEY)).isNull();
        assertThat(output).contains("GET /api/v1/things -> 204").doesNotContain("someone@example.com");
    }

    @Test
    void reusesValidClientRequestId() {
        assertThat(RequestIdFilter.resolve("abc-123")).isEqualTo("abc-123");
    }

    @Test
    void generatesIdWhenMissingOrInvalid() {
        assertThat(RequestIdFilter.resolve(null)).matches("[a-f0-9]{16}");
        assertThat(RequestIdFilter.resolve("bad id; drop")).matches("[a-f0-9]{16}");
        assertThat(RequestIdFilter.resolve("x".repeat(65))).matches("[a-f0-9]{16}");
    }
}
