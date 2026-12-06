package com.evshare.vehicle;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Vehicle and connector-type APIs end to end with real tokens against MySQL 8.4
 * (Testcontainers): ownership, default vehicle, validation, limits and database effects.
 * Skipped without Docker.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
class VehicleIT {

    static final String PASSWORD = "Charge-2026";
    static final String ORIGIN = "http://localhost:5173";
    static final String IMAGE_UUID = "3f2a1c9e-8d4b-4e7a-9c1d-2b5e6f7a8b9c";
    static final AtomicInteger SEQ = new AtomicInteger();

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbc;

    final JsonMapper json = JsonMapper.builder().build();
    final HttpClient client = HttpClient.newHttpClient();

    @Test
    void connectorTypesArePublicReferenceData() throws Exception {
        Res types = get("/api/v1/public/connector-types", null);
        assertThat(types.status).isEqualTo(200);
        assertThat(types.body.valueStream().map(n -> n.get("code").asString()).toList())
                .containsExactly("TYPE_1", "TYPE_2", "CCS1", "CCS2", "CHADEMO", "GB_T", "NACS", "DOMESTIC_SOCKET");
        JsonNode ccs2 = types.body.get(3);
        assertThat(ccs2.get("name").asString()).isEqualTo("CCS Combo 2");
        assertThat(ccs2.get("currentType").asString()).isEqualTo("DC");
    }

    @Test
    void vehicleIsCreatedReadUpdatedAndSoftDeleted() throws Exception {
        Account a = account();
        Map<String, Object> body = vehicle("ka-01 ab 1234", List.of("ccs2"));
        body.put("variant", "Empowered+ LR");
        body.put("nickname", "Daily car");
        body.put("modelYear", 2024);
        body.put("imageKey", "vehicles/" + a.id + "/" + IMAGE_UUID + ".jpg");
        Res created = post("/api/v1/vehicles", body, a.token);
        assertThat(created.status).as(created.raw).isEqualTo(201);
        long id = created.body.get("id").asLong();
        assertThat(created.headers.firstValue("Location")).hasValue("/api/v1/vehicles/" + id);
        JsonNode v = created.body;
        assertThat(v.get("manufacturer").asString()).isEqualTo("Tata");
        assertThat(v.get("model").asString()).isEqualTo("Nexon EV");
        assertThat(v.get("variant").asString()).isEqualTo("Empowered+ LR");
        assertThat(v.get("registrationNumber").asString()).isEqualTo("KA01AB1234");
        assertThat(texts(v.get("connectorTypes"))).containsExactly("CCS2");
        assertThat(texts(v.get("compatibleConnectorTypes"))).containsExactly("CCS2", "TYPE_2");
        assertThat(v.get("batteryCapacityKwh").decimalValue()).isEqualByComparingTo("40.5");
        assertThat(v.get("acChargingKw").decimalValue()).isEqualByComparingTo("7.2");
        assertThat(v.get("dcChargingKw").decimalValue()).isEqualByComparingTo("60");
        assertThat(v.get("isDefault").asBoolean()).as("first vehicle is the default").isTrue();
        assertThat(v.get("createdAt")).isNotNull();

        assertThat(get("/api/v1/vehicles/" + id, a.token).body.get("modelYear").asInt()).isEqualTo(2024);

        Map<String, Object> replaced = vehicle(null, List.of("TYPE_2", "DOMESTIC_SOCKET"));
        replaced.remove("dcChargingKw");
        replaced.put("model", "Tiago EV");
        Res updated = put("/api/v1/vehicles/" + id, replaced, a.token);
        assertThat(updated.status).as(updated.raw).isEqualTo(200);
        assertThat(updated.body.get("model").asString()).isEqualTo("Tiago EV");
        assertThat(updated.body.get("variant")).as("omitted optional fields are cleared").isNull();
        assertThat(updated.body.get("registrationNumber")).isNull();
        assertThat(updated.body.get("dcChargingKw")).isNull();
        assertThat(updated.body.get("imageKey")).isNull();
        assertThat(updated.body.get("isDefault").asBoolean()).isTrue();
        assertThat(jdbc.queryForList("SELECT connector_type FROM vehicle_connectors WHERE vehicle_id = ? ORDER BY 1",
                String.class, id)).containsExactly("DOMESTIC_SOCKET", "TYPE_2");

        assertThat(send("DELETE", "/api/v1/vehicles/" + id, null, a.token).status).isEqualTo(204);
        assertThat(get("/api/v1/vehicles/" + id, a.token).status).isEqualTo(404);
        assertThat(get("/api/v1/vehicles", a.token).body.size()).isZero();
        assertThat(jdbc.queryForObject("SELECT deleted_at IS NOT NULL FROM vehicles WHERE id = ?", Boolean.class, id))
                .as("soft delete keeps the row").isTrue();
    }

    @Test
    void defaultVehicleCanBeChangedAndMovesOnDelete() throws Exception {
        Account a = account();
        long first = post("/api/v1/vehicles", vehicle("KA01AA0001", List.of("CCS2")), a.token).body.get("id").asLong();
        long second = post("/api/v1/vehicles", vehicle("KA01AA0002", List.of("CCS2")), a.token).body.get("id").asLong();
        long third = post("/api/v1/vehicles", vehicle("KA01AA0003", List.of("CCS2", "TYPE_2")), a.token).body.get("id").asLong();
        assertThat(get("/api/v1/vehicles/" + second, a.token).body.get("isDefault").asBoolean()).isFalse();

        Res selected = post("/api/v1/vehicles/" + third + "/set-default", null, a.token);
        assertThat(selected.status).as(selected.raw).isEqualTo(200);
        assertThat(selected.body.get("isDefault").asBoolean()).isTrue();
        assertThat(post("/api/v1/vehicles/" + third + "/set-default", null, a.token).status)
                .as("idempotent").isEqualTo(200);
        Res list = get("/api/v1/vehicles", a.token);
        assertThat(list.body.valueStream().map(n -> n.get("id").asLong()).toList())
                .as("default first, then oldest").containsExactly(third, first, second);
        assertThat(list.body.valueStream().filter(n -> n.get("isDefault").asBoolean()).count()).isEqualTo(1);

        assertThat(send("DELETE", "/api/v1/vehicles/" + third, null, a.token).status).isEqualTo(204);
        assertThat(get("/api/v1/vehicles/" + first, a.token).body.get("isDefault").asBoolean())
                .as("oldest remaining becomes default").isTrue();
    }

    @Test
    void otherUsersVehiclesAreInvisible() throws Exception {
        Account owner = account();
        Account other = account();
        long id = post("/api/v1/vehicles", vehicle("MH12AB0001", List.of("CCS2")), owner.token).body.get("id").asLong();
        List<Res> attempts = List.of(get("/api/v1/vehicles/" + id, other.token),
                put("/api/v1/vehicles/" + id, vehicle(null, List.of("CCS2")), other.token),
                post("/api/v1/vehicles/" + id + "/set-default", null, other.token),
                send("DELETE", "/api/v1/vehicles/" + id, null, other.token));
        for (Res res : attempts) {
            assertThat(res.status).as(res.raw).isEqualTo(404);
            assertThat(res.code()).isEqualTo("NOT_FOUND");
        }
        assertThat(get("/api/v1/vehicles", other.token).body.size()).isZero();
        assertThat(get("/api/v1/vehicles/" + id, owner.token).body.get("model").asString()).isEqualTo("Nexon EV");
        assertThat(get("/api/v1/vehicles", null).status).isEqualTo(401);

        Res sameRegistration = post("/api/v1/vehicles", vehicle("MH12AB0001", List.of("CCS2")), other.token);
        assertThat(sameRegistration.status).as("registration is unique per user only").isEqualTo(201);
    }

    @Test
    void validationRules() throws Exception {
        Account a = account();
        Account b = account();
        Res unknown = post("/api/v1/vehicles", vehicle(null, List.of("TYPE_9")), a.token);
        assertThat(unknown.status).isEqualTo(400);
        assertThat(fieldCodes(unknown)).containsExactly("connectorTypes:INVALID_CONNECTOR_TYPE");

        Res dcOnAcOnly = post("/api/v1/vehicles", vehicle(null, List.of("TYPE_2")), a.token);
        assertThat(fieldCodes(dcOnAcOnly)).containsExactly("dcChargingKw:DC_NOT_SUPPORTED");

        Map<String, Object> foreignImage = vehicle(null, List.of("CCS2"));
        foreignImage.put("imageKey", "vehicles/" + b.id + "/" + IMAGE_UUID + ".jpg");
        assertThat(fieldCodes(post("/api/v1/vehicles", foreignImage, a.token)))
                .containsExactly("imageKey:INVALID_IMAGE_KEY");

        assertThat(fieldCodes(post("/api/v1/vehicles", vehicle("KA 01 / 12", List.of("CCS2")), a.token)))
                .containsExactly("registrationNumber:INVALID_REGISTRATION");

        Map<String, Object> missing = vehicle(null, List.of("CCS2"));
        missing.remove("batteryCapacityKwh");
        missing.remove("manufacturer");
        Res required = post("/api/v1/vehicles", missing, a.token);
        assertThat(required.status).isEqualTo(400);
        assertThat(required.body.get("fieldErrors").valueStream().map(n -> n.get("field").asString()).toList())
                .contains("batteryCapacityKwh", "manufacturer");

        assertThat(post("/api/v1/vehicles", vehicle("KA01ZZ9999", List.of("CCS2")), a.token).status).isEqualTo(201);
        Res duplicate = post("/api/v1/vehicles", vehicle("ka01-zz-9999", List.of("CCS2")), a.token);
        assertThat(duplicate.status).isEqualTo(409);
        assertThat(duplicate.code()).isEqualTo("VEHICLE_ALREADY_REGISTERED");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM vehicles WHERE user_id = ?", Integer.class, a.id))
                .isEqualTo(1);
    }

    @Test
    void aUserCanOwnUpToTenVehicles() throws Exception {
        Account a = account();
        for (int i = 0; i < 10; i++) {
            assertThat(post("/api/v1/vehicles", vehicle(null, List.of("CCS2")), a.token).status).isEqualTo(201);
        }
        Res eleventh = post("/api/v1/vehicles", vehicle(null, List.of("CCS2")), a.token);
        assertThat(eleventh.status).isEqualTo(422);
        assertThat(eleventh.code()).isEqualTo("VEHICLE_LIMIT_REACHED");
        assertThat(eleventh.body.get("details").get("maxVehicles").asInt()).isEqualTo(10);
        assertThat(get("/api/v1/vehicles", a.token).body.size()).isEqualTo(10);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM vehicles WHERE user_id = ? AND is_default",
                Integer.class, a.id)).isEqualTo(1);
    }

    // ------------------------------------------------------------ helpers

    record Res(int status, JsonNode body, String raw, java.net.http.HttpHeaders headers) {
        String code() {
            return body == null || body.get("code") == null ? null : body.get("code").asString();
        }
    }

    record Account(long id, String email, String token) {
    }

    private static Map<String, Object> vehicle(String registration, List<String> connectors) {
        Map<String, Object> body = new HashMap<>();
        body.put("manufacturer", "Tata");
        body.put("model", "Nexon EV");
        body.put("registrationNumber", registration);
        body.put("connectorTypes", connectors);
        body.put("batteryCapacityKwh", 40.5);
        body.put("acChargingKw", 7.2);
        body.put("dcChargingKw", 60);
        return body;
    }

    private static List<String> fieldCodes(Res res) {
        assertThat(res.status).as(res.raw).isEqualTo(400);
        return res.body.get("fieldErrors").valueStream()
                .map(n -> n.get("field").asString() + ":" + n.get("code").asString()).toList();
    }

    private Account account() throws Exception {
        String email = "vehicle" + SEQ.incrementAndGet() + "-" + System.nanoTime() + "@evshare.test";
        Res registered = post("/api/v1/auth/register", Map.of("fullName", "Test User", "email", email, "password",
                PASSWORD, "acceptTerms", true), null);
        assertThat(registered.status).as(registered.raw).isEqualTo(201);
        long id = registered.body.get("id").asLong();
        jdbc.update("UPDATE users SET status = 'ACTIVE', email_verified_at = NOW(6) WHERE id = ?", id);
        return new Account(id, email, login(email));
    }

    private String login(String email) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/auth/login"))
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(
                        Map.of("email", email, "password", PASSWORD))))
                .header("Content-Type", "application/json").header("Origin", ORIGIN).build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return json.readTree(response.body()).get("accessToken").asString();
    }

    private static List<String> texts(JsonNode array) {
        return array.valueStream().map(JsonNode::asString).toList();
    }

    private Res get(String path, String token) throws Exception {
        return send("GET", path, null, token);
    }

    private Res post(String path, Object body, String token) throws Exception {
        return send("POST", path, body, token);
    }

    private Res put(String path, Object body, String token) throws Exception {
        return send("PUT", path, body, token);
    }

    private Res send(String method, String path, Object body, String token) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)))
                .header("Content-Type", "application/json");
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        HttpResponse<String> response = client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
        String raw = response.body();
        JsonNode node = raw == null || raw.isBlank() ? null : json.readTree(raw);
        return new Res(response.statusCode(), node, raw == null ? "" : raw, response.headers());
    }
}
