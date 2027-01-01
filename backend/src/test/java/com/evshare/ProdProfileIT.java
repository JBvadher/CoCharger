package com.evshare;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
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

/**
 * Starts the application with the prod profile (datasource from Testcontainers) to check
 * production defaults: OpenAPI and Swagger UI are off, no dev seed data, health still public,
 * the refresh cookie is always {@code Secure}.
 */
// prod has no JWT_SECRET / DATA_ENCRYPTION_KEY defaults (startup fails without them); supply test-only keys.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"JWT_SECRET=dGVzdC1vbmx5LXByb2QtcHJvZmlsZS1qd3Qta2V5LTAwMDA=",
                "DATA_ENCRYPTION_KEY=dGVzdC1vbmx5LWRhdGEtZW5jcnlwdGlvbi1rZXktMDA="})
@ActiveProfiles("prod")
@Testcontainers(disabledWithoutDocker = true)
class ProdProfileIT {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void apiDocsAreDisabled() throws Exception {
        assertThat(get("/api/v1/openapi.json").statusCode()).isEqualTo(404);
        assertThat(get("/api/v1/swagger-ui/index.html").statusCode()).isEqualTo(404);
    }

    @Test
    void healthIsUpAndNoSeedDataIsLoaded() throws Exception {
        assertThat(get("/api/v1/health/readiness").statusCode()).isEqualTo(200);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM users", Integer.class)).isZero();
    }

    @Test
    void refreshCookieIsAlwaysSecureAndEmailLinksAreNeverLogged(
            @Autowired com.evshare.auth.AuthProperties auth) {
        assertThat(auth.cookieSecure()).isTrue();
        assertThat(auth.logTokenLinks()).isFalse();
        assertThat(auth.allowEphemeralJwtSecret()).isFalse();
    }

    @Test
    void paymentsAreOffUntilAProviderIsConfigured(@Autowired com.evshare.payment.PaymentGateway gateway) {
        assertThat(gateway.provider()).isEqualTo("NONE");
    }

    private HttpResponse<String> get(String path) throws Exception {
        try (HttpClient client = HttpClient.newHttpClient()) {
            HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET().build();
            return client.send(request, HttpResponse.BodyHandlers.ofString());
        }
    }
}
