package com.evshare.common.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.evshare.common.config.AppProperties;
import com.evshare.common.config.ClockConfig;
import com.evshare.common.error.ErrorResponseFactory;
import com.evshare.security.WebSecurityTestConfig;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

class CorsConfigTest {

    static final String ALLOWED = "https://admin.example.com";

    @Nested
    @WebMvcTest(controllers = TestController.class, properties = {
            "app.base-url=http://localhost:5173", "app.currency=INR", "app.default-time-zone=Asia/Kolkata",
            "app.cors.allowed-origins=" + ALLOWED})
    @Import({TestController.class, CorsConfig.class, WebSecurityTestConfig.class, ErrorResponseFactory.class,
            ClockConfig.class, RequestIdFilter.class})
    @EnableConfigurationProperties(AppProperties.class)
    class WithAllowedOrigin {

        @Autowired
        MockMvc mvc;

        @Test
        void preflightFromAllowedOriginSucceedsWithoutAuthentication() throws Exception {
            mvc.perform(options("/api/v1/test").header(HttpHeaders.ORIGIN, ALLOWED)
                            .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                            .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "Authorization, Content-Type"))
                    .andExpect(status().isOk())
                    .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, ALLOWED))
                    .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS, "true"))
                    .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_MAX_AGE, "3600"));
        }

        @Test
        void preflightFromOtherOriginIsRejected() throws Exception {
            mvc.perform(options("/api/v1/test").header(HttpHeaders.ORIGIN, "https://evil.example.org")
                            .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                    .andExpect(status().isForbidden())
                    .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
        }

        @Test
        void actualRequestExposesRequestIdHeader() throws Exception {
            mvc.perform(get("/api/v1/health").header(HttpHeaders.ORIGIN, ALLOWED))
                    .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, ALLOWED))
                    .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS,
                            org.hamcrest.Matchers.containsString(RequestIdFilter.HEADER)));
        }
    }

    @Nested
    @WebMvcTest(controllers = TestController.class, properties = {
            "app.base-url=http://localhost:5173", "app.currency=INR", "app.default-time-zone=Asia/Kolkata"})
    @Import({TestController.class, CorsConfig.class, WebSecurityTestConfig.class, ErrorResponseFactory.class,
            ClockConfig.class, RequestIdFilter.class})
    @EnableConfigurationProperties(AppProperties.class)
    class WithoutOrigins {

        @Autowired
        MockMvc mvc;

        @Test
        void noCorsHeadersAreSentByDefault() throws Exception {
            mvc.perform(options("/api/v1/test").header(HttpHeaders.ORIGIN, ALLOWED)
                            .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                    .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
        }
    }

    @RestController
    static class TestController {

        @GetMapping("/api/v1/test")
        String test() {
            return "ok";
        }
    }
}
