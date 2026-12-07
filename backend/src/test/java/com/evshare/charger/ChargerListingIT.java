package com.evshare.charger;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Charger listing management end to end against MySQL 8.4 (Testcontainers) with real tokens and
 * a temporary storage directory: a verified host creates a draft, completes it, adds photos,
 * submits; an admin reviews; the host publishes, pauses, resumes, edits and archives. Checks
 * ownership (404 for other hosts), that unapproved listings are never published, the price
 * history, the material-edit rule and that photos are stored without metadata. Skipped without
 * Docker.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
class ChargerListingIT {

    static final String PASSWORD = "Charge-2026";
    static final String ORIGIN = "http://localhost:5173";
    static final AtomicInteger SEQ = new AtomicInteger();

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @TempDir
    static Path storageDir;

    @DynamicPropertySource
    static void storage(DynamicPropertyRegistry registry) {
        registry.add("app.storage.dir", () -> storageDir.toString());
    }

    @LocalServerPort
    int port;

    @Autowired
    JdbcTemplate jdbc;

    final JsonMapper json = JsonMapper.builder().build();
    final HttpClient client = HttpClient.newHttpClient();

    @Test
    void hostTakesAListingFromDraftToPublishedAndArchived() throws Exception {
        Account driver = account();
        assertThat(post("/api/v1/host/chargers", Map.of("name", "Driveway charger"), driver.token).status)
                .as("drivers are not hosts").isEqualTo(403);
        Account pending = host(false);
        Res notVerified = post("/api/v1/host/chargers", Map.of("name", "Driveway charger"), pending.token);
        assertThat(notVerified.status).isEqualTo(403);
        assertThat(notVerified.code()).isEqualTo("HOST_NOT_VERIFIED");

        Account host = host(true);
        // Save as draft: only the name is required.
        Res draft = post("/api/v1/host/chargers", Map.of("name", "Indiranagar driveway Type 2"), host.token);
        assertThat(draft.status).as(draft.raw).isEqualTo(201);
        long id = draft.body.get("id").asLong();
        assertThat(draft.body.get("status").asString()).isEqualTo("DRAFT");
        assertThat(draft.body.get("canSubmit").asBoolean()).isFalse();
        assertThat(texts(draft.body.get("missingFields"))).containsExactly("description", "propertyType", "address",
                "chargerType", "connectorTypes", "powerKw", "parkingType", "pricing", "photos", "availability");
        Res early = post("/api/v1/host/chargers/" + id + "/submit", null, host.token);
        assertThat(early.status).isEqualTo(422);
        assertThat(early.code()).isEqualTo("CHARGER_LISTING_INCOMPLETE");

        // Validation.
        Map<String, Object> partial = new HashMap<>(Map.of("name", "Indiranagar driveway Type 2", "city", "Bengaluru"));
        Res incompleteAddress = put("/api/v1/host/chargers/" + id, partial, host.token);
        assertThat(incompleteAddress.status).isEqualTo(400);
        assertThat(incompleteAddress.raw).contains("ADDRESS_INCOMPLETE");
        Map<String, Object> wrongPlug = listing(80);
        wrongPlug.put("connectorTypes", List.of("CHADEMO"));
        assertThat(put("/api/v1/host/chargers/" + id, wrongPlug, host.token).raw).contains("CONNECTOR_NOT_SUPPORTED");
        Map<String, Object> badPin = listing(80);
        badPin.put("pinCode", "56003");
        assertThat(put("/api/v1/host/chargers/" + id, badPin, host.token).status).isEqualTo(400);

        // Complete the draft.
        Res complete = put("/api/v1/host/chargers/" + id, listing(80), host.token);
        assertThat(complete.status).as(complete.raw).isEqualTo(200);
        assertThat(complete.body.get("status").asString()).isEqualTo("DRAFT");
        assertThat(texts(complete.body.get("missingFields"))).containsExactly("photos", "availability");
        assertThat(complete.body.get("address").get("city").asString()).isEqualTo("Bengaluru");
        assertThat(complete.body.get("pricing").get("currency").asString()).isEqualTo("INR");
        assertThat(complete.body.get("pricing").get("hourlyRate").decimalValue()).isEqualByComparingTo("80.00");
        assertThat(texts(complete.body.get("amenities").valueStream().map(a -> a.get("code")).toList()))
                .containsExactly("COVERED_PARKING", "CCTV");
        assertThat(complete.body.get("numberOfConnectors").asInt()).isEqualTo(1);
        assertPublicLocationIsObfuscated(complete.body);
        assertThat(jdbc.queryForObject("SELECT address_type FROM addresses a JOIN chargers c ON c.address_id = a.id"
                + " WHERE c.id = ?", String.class, id)).isEqualTo("CHARGER_SITE");
        // Draft price edits are corrected in place.
        put("/api/v1/host/chargers/" + id, listing(90), host.token);
        assertThat(priceRows(id)).isEqualTo(1);

        // Photos: invalid file, then a PNG with hidden metadata.
        Res notImage = upload(host.token, id, "%PDF-1.7 fake".getBytes(StandardCharsets.US_ASCII));
        assertThat(notImage.status).isEqualTo(400);
        assertThat(notImage.raw).contains("INVALID_IMAGE_FILE");
        Res photo = upload(host.token, id, TestImages.pngWithMetadata(1200, 900));
        assertThat(photo.status).as(photo.raw).isEqualTo(200);
        JsonNode first = photo.body.get("photos").get(0);
        assertThat(first.get("cover").asBoolean()).isTrue();
        assertThat(first.get("contentType").asString()).isEqualTo("image/jpeg");
        assertThat(photo.raw).doesNotContain("charger-photos/");
        String key = jdbc.queryForObject("SELECT storage_key FROM charger_images WHERE charger_id = ?", String.class, id);
        assertThat(new String(Files.readAllBytes(storageDir.resolve(key)), StandardCharsets.ISO_8859_1))
                .doesNotContain(TestImages.SECRET);
        HttpResponse<byte[]> image = download("/api/v1/host/chargers/" + id + "/photos/" + first.get("id").asLong(),
                host.token);
        assertThat(image.statusCode()).isEqualTo(200);
        assertThat(image.headers().firstValue("Content-Type")).hasValue("image/jpeg");
        Res second = upload(host.token, id, TestImages.image("jpeg", 800, 600));
        long secondId = second.body.get("photos").get(1).get("id").asLong();
        Res cover = post("/api/v1/host/chargers/" + id + "/photos/" + secondId + "/cover", null, host.token);
        assertThat(cover.body.get("photos").get(1).get("cover").asBoolean()).isTrue();
        assertThat(cover.body.get("photos").get(0).get("cover").asBoolean()).isFalse();
        // Everything but the weekly availability is in place.
        assertThat(cover.body.get("canSubmit").asBoolean()).isFalse();
        assertThat(texts(cover.body.get("missingFields"))).containsExactly("availability");

        // Ownership: other hosts and anonymous callers cannot see or change it.
        Account other = host(true);
        assertThat(get("/api/v1/host/chargers/" + id, other.token).status).isEqualTo(404);
        assertThat(put("/api/v1/host/chargers/" + id, listing(10), other.token).status).isEqualTo(404);
        assertThat(post("/api/v1/host/chargers/" + id + "/archive", null, other.token).status).isEqualTo(404);
        assertThat(download("/api/v1/host/chargers/" + id + "/photos/" + secondId, other.token).statusCode())
                .isEqualTo(404);
        assertThat(get("/api/v1/host/chargers/" + id, null).status).isEqualTo(401);
        assertThat(get("/api/v1/admin/chargers", host.token).status).isEqualTo(403);

        // Submit (weekly availability is required); locked while waiting for review.
        Res noSchedule = post("/api/v1/host/chargers/" + id + "/submit", null, host.token);
        assertThat(noSchedule.status).isEqualTo(422);
        assertThat(noSchedule.raw).contains("availability");
        setAvailability(host, id);
        Res submitted = post("/api/v1/host/chargers/" + id + "/submit", null, host.token);
        assertThat(submitted.status).as(submitted.raw).isEqualTo(200);
        assertThat(submitted.body.get("status").asString()).isEqualTo("SUBMITTED");
        Res locked = put("/api/v1/host/chargers/" + id, listing(90), host.token);
        assertThat(locked.status).isEqualTo(409);
        assertThat(locked.code()).isEqualTo("CHARGER_LISTING_LOCKED");
        assertThat(post("/api/v1/host/chargers/" + id + "/resume", null, host.token).code())
                .isEqualTo("CHARGER_STATUS_CONFLICT");
        assertNotPublished(id);

        // Admin review.
        Account admin = admin();
        Res queue = get("/api/v1/admin/chargers?size=100", admin.token);
        assertThat(queue.body.get("items").valueStream().map(n -> n.get("id").asLong())).contains(id);
        assertThat(post("/api/v1/admin/chargers/" + id + "/approve", null, admin.token).code())
                .isEqualTo("CHARGER_STATUS_CONFLICT");
        assertThat(post("/api/v1/admin/chargers/" + id + "/start-review", null, admin.token).status).isEqualTo(200);
        assertNotPublished(id);
        Res approved = post("/api/v1/admin/chargers/" + id + "/approve", null, admin.token);
        assertThat(approved.body.get("status").asString()).isEqualTo("APPROVED");
        assertNotPublished(id);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM admin_audit_logs WHERE target_type = 'CHARGER'"
                + " AND target_id = ? AND action IN ('CHARGER_REVIEW_STARTED', 'CHARGER_APPROVED')", Integer.class, id))
                .isEqualTo(2);

        // Publish, pause, resume.
        Res published = post("/api/v1/host/chargers/" + id + "/resume", null, host.token);
        assertThat(published.body.get("status").asString()).isEqualTo("PUBLISHED");
        assertThat(jdbc.queryForObject("SELECT published FROM chargers WHERE id = ?", Boolean.class, id)).isTrue();
        Res paused = post("/api/v1/host/chargers/" + id + "/pause", null, host.token);
        assertThat(paused.body.get("status").asString()).isEqualTo("PAUSED");
        assertNotPublished(id);
        assertThat(post("/api/v1/host/chargers/" + id + "/pause", null, host.token).status).isEqualTo(409);
        assertThat(post("/api/v1/host/chargers/" + id + "/resume", null, host.token).body.get("status").asString())
                .isEqualTo("PUBLISHED");

        // Non-material edit (price, name): stays published, price history kept.
        Map<String, Object> repriced = listing(120);
        repriced.put("name", "Indiranagar driveway Type 2 (7.4 kW)");
        Res priceChange = put("/api/v1/host/chargers/" + id, repriced, host.token);
        assertThat(priceChange.body.get("status").asString()).isEqualTo("PUBLISHED");
        assertThat(priceChange.body.get("pricing").get("hourlyRate").decimalValue()).isEqualByComparingTo("120.00");
        assertThat(priceRows(id)).isEqualTo(2);
        // The last photo of an approved listing cannot be removed.
        long coverId = priceChange.body.get("photos").get(1).get("id").asLong();
        long otherPhoto = priceChange.body.get("photos").get(0).get("id").asLong();
        assertThat(delete("/api/v1/host/chargers/" + id + "/photos/" + otherPhoto, host.token).status).isEqualTo(200);
        Res lastPhoto = delete("/api/v1/host/chargers/" + id + "/photos/" + coverId, host.token);
        assertThat(lastPhoto.code()).isEqualTo("CHARGER_PHOTO_REQUIRED");

        // Material edit (power): back to review and hidden.
        Map<String, Object> morePower = listing(120);
        morePower.put("powerKw", 11.0);
        Res material = put("/api/v1/host/chargers/" + id, morePower, host.token);
        assertThat(material.body.get("status").asString()).isEqualTo("SUBMITTED");
        assertNotPublished(id);

        // Archive (final) and default list without archived listings.
        Res archived = post("/api/v1/host/chargers/" + id + "/archive", null, host.token);
        assertThat(archived.body.get("status").asString()).isEqualTo("ARCHIVED");
        assertThat(put("/api/v1/host/chargers/" + id, listing(120), host.token).code())
                .isEqualTo("CHARGER_LISTING_LOCKED");
        assertThat(post("/api/v1/host/chargers/" + id + "/archive", null, host.token).status).isEqualTo(409);
        assertThat(get("/api/v1/host/chargers", host.token).body.get("totalItems").asInt()).isZero();
        Res archivedList = get("/api/v1/host/chargers?status=ARCHIVED", host.token);
        assertThat(archivedList.body.get("items").get(0).get("id").asLong()).isEqualTo(id);
        assertThat(archivedList.body.get("items").get(0).get("city").asString()).isEqualTo("Bengaluru");
    }

    @Test
    void adminRejectsSuspendsReinstatesAndCannotModerateOwnListings() throws Exception {
        Account host = host(true);
        long id = submittedListing(host);
        Account admin = admin();

        Res blank = post("/api/v1/admin/chargers/" + id + "/reject", Map.of("reason", " "), admin.token);
        assertThat(blank.status).isEqualTo(400);
        Res rejected = post("/api/v1/admin/chargers/" + id + "/reject",
                Map.of("reason", "Photos do not show the charger."), admin.token);
        assertThat(rejected.body.get("status").asString()).isEqualTo("REJECTED");
        Res seen = get("/api/v1/host/chargers/" + id, host.token);
        assertThat(seen.body.get("rejectionReason").asString()).isEqualTo("Photos do not show the charger.");
        assertThat(seen.body.get("canSubmit").asBoolean()).isTrue();
        // Host fixes and resubmits.
        assertThat(upload(host.token, id, TestImages.image("jpeg", 1024, 768)).status).isEqualTo(200);
        assertThat(post("/api/v1/host/chargers/" + id + "/submit", null, host.token).body.get("status").asString())
                .isEqualTo("SUBMITTED");
        post("/api/v1/admin/chargers/" + id + "/start-review", null, admin.token);
        post("/api/v1/admin/chargers/" + id + "/approve", null, admin.token);
        post("/api/v1/host/chargers/" + id + "/resume", null, host.token);

        // Suspension hides the listing; the host cannot resume or edit it.
        Res suspended = post("/api/v1/admin/chargers/" + id + "/suspend", Map.of("reason", "Safety complaint"),
                admin.token);
        assertThat(suspended.body.get("status").asString()).isEqualTo("SUSPENDED");
        assertThat(suspended.body.get("suspensionReason").asString()).isEqualTo("Safety complaint");
        assertNotPublished(id);
        assertThat(post("/api/v1/host/chargers/" + id + "/resume", null, host.token).status).isEqualTo(409);
        assertThat(put("/api/v1/host/chargers/" + id, listing(80), host.token).code()).isEqualTo("CHARGER_LISTING_LOCKED");
        Res reinstated = post("/api/v1/admin/chargers/" + id + "/reinstate", Map.of("reason", "Resolved"), admin.token);
        assertThat(reinstated.body.get("status").asString()).isEqualTo("APPROVED");
        assertNotPublished(id);

        // Admin edits are allowed and audited.
        Map<String, Object> fixed = listing(80);
        fixed.put("description", "Corrected by support.");
        Res edited = put("/api/v1/admin/chargers/" + id, fixed, admin.token);
        assertThat(edited.status).as(edited.raw).isEqualTo(200);
        assertThat(edited.body.get("description").asString()).isEqualTo("Corrected by support.");
        Res photo = get("/api/v1/admin/chargers/" + id, admin.token);
        long photoId = photo.body.get("photos").get(0).get("id").asLong();
        assertThat(download("/api/v1/admin/chargers/" + id + "/photos/" + photoId, admin.token).statusCode())
                .isEqualTo(200);

        // An admin who is also a host cannot moderate their own listing.
        Account adminHost = host(true);
        jdbc.update("INSERT INTO user_roles (user_id, role_id) SELECT ?, id FROM roles WHERE code = 'ADMIN'",
                adminHost.id);
        long own = submittedListing(adminHost);
        Res self = post("/api/v1/admin/chargers/" + own + "/start-review", null, adminHost.token);
        assertThat(self.status).isEqualTo(422);
        assertThat(self.code()).isEqualTo("SELF_ACTION_NOT_ALLOWED");

        Res archived = post("/api/v1/admin/chargers/" + id + "/archive", Map.of("reason", "Host left"), admin.token);
        assertThat(archived.body.get("status").asString()).isEqualTo("ARCHIVED");
        assertThat(get("/api/v1/admin/chargers/999999", admin.token).status).isEqualTo(404);
    }

    @Test
    void listingAndPhotoLimitsApply() throws Exception {
        Account host = host(true);
        jdbc.update("UPDATE system_settings SET setting_value = '2' WHERE setting_key = 'host.max_chargers'");
        try {
            assertThat(post("/api/v1/host/chargers", Map.of("name", "First charger"), host.token).status).isEqualTo(201);
            long second = post("/api/v1/host/chargers", Map.of("name", "Second charger"), host.token).body.get("id")
                    .asLong();
            Res third = post("/api/v1/host/chargers", Map.of("name", "Third charger"), host.token);
            assertThat(third.status).isEqualTo(422);
            assertThat(third.code()).isEqualTo("CHARGER_LIMIT_REACHED");
            // Archived listings do not count.
            post("/api/v1/host/chargers/" + second + "/archive", null, host.token);
            assertThat(post("/api/v1/host/chargers", Map.of("name", "Third charger"), host.token).status)
                    .isEqualTo(201);
        } finally {
            jdbc.update("UPDATE system_settings SET setting_value = '20' WHERE setting_key = 'host.max_chargers'");
        }
        long id = post("/api/v1/host/chargers", Map.of("name", "Photo charger"), host.token).body.get("id").asLong();
        byte[] jpeg = TestImages.image("jpeg", 640, 480);
        for (int i = 0; i < 10; i++) {
            assertThat(upload(host.token, id, jpeg).status).isEqualTo(200);
        }
        Res eleventh = upload(host.token, id, jpeg);
        assertThat(eleventh.status).isEqualTo(422);
        assertThat(eleventh.code()).isEqualTo("CHARGER_PHOTO_LIMIT_REACHED");
        assertThat(get("/api/v1/public/amenities", null).body.size()).isEqualTo(10);
    }

    // ------------------------------------------------------------ helpers

    private long submittedListing(Account host) throws Exception {
        Res created = post("/api/v1/host/chargers", listing(80), host.token);
        assertThat(created.status).as(created.raw).isEqualTo(201);
        long id = created.body.get("id").asLong();
        assertThat(upload(host.token, id, TestImages.image("jpeg", 800, 600)).status).isEqualTo(200);
        setAvailability(host, id);
        Res submitted = post("/api/v1/host/chargers/" + id + "/submit", null, host.token);
        assertThat(submitted.status).as(submitted.raw).isEqualTo(200);
        return id;
    }

    private void setAvailability(Account host, long id) throws Exception {
        Res set = post("/api/v1/host/chargers/" + id + "/availability", Map.of("weeklySchedule", Map.of(
                "operatingDays", List.of("MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY"),
                "dailyStart", "08:00", "dailyEnd", "20:00")), host.token);
        assertThat(set.status).as(set.raw).isEqualTo(201);
    }

    private void assertNotPublished(long id) {
        assertThat(jdbc.queryForObject("SELECT published FROM chargers WHERE id = ?", Boolean.class, id)).isFalse();
    }

    private void assertPublicLocationIsObfuscated(JsonNode listing) {
        double lat = listing.get("address").get("latitude").asDouble();
        double lng = listing.get("address").get("longitude").asDouble();
        double pubLat = listing.get("publicLocation").get("latitude").asDouble();
        double pubLng = listing.get("publicLocation").get("longitude").asDouble();
        assertThat(PublicLocationTest.distanceMetres(lat, lng, pubLat, pubLng)).isBetween(199.0, 501.0);
    }

    private int priceRows(long id) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM charger_pricing WHERE charger_id = ?", Integer.class, id);
    }

    private static Map<String, Object> listing(int hourlyRate) {
        Map<String, Object> m = new HashMap<>();
        m.put("name", "Indiranagar driveway Type 2");
        m.put("description", "Wall box on a private driveway.");
        m.put("propertyType", "HOUSE");
        m.put("addressLine1", "1 Test Lane, 12th Main");
        m.put("locality", "Indiranagar");
        m.put("city", "Bengaluru");
        m.put("state", "Karnataka");
        m.put("pinCode", "560038");
        m.put("country", "IN");
        m.put("latitude", new BigDecimal("12.971900"));
        m.put("longitude", new BigDecimal("77.641200"));
        m.put("chargerType", "AC");
        m.put("connectorTypes", List.of("TYPE_2"));
        m.put("powerKw", new BigDecimal("7.4"));
        m.put("manufacturer", "Tata Power");
        m.put("model", "EZ Home 7.4");
        m.put("tetheredCable", true);
        m.put("parkingType", "DRIVEWAY");
        m.put("parkingDetails", "Fits an SUV");
        m.put("accessInstructions", "Gate code is shared after booking.");
        m.put("amenities", List.of("cctv", "COVERED_PARKING"));
        m.put("pricing", Map.of("hourlyRate", hourlyRate));
        return m;
    }

    record Res(int status, JsonNode body, String raw) {
        String code() {
            return body == null || body.get("code") == null ? null : body.get("code").asString();
        }
    }

    record Account(long id, String email, String token) {
    }

    private Account host(boolean verified) throws Exception {
        Account account = account();
        put("/api/v1/profile/phone", Map.of("phone", "+919876543210"), account.token);
        Res enabled = post("/api/v1/users/me/host-capability", Map.of("displayName", "Ravi's Driveway"), account.token);
        assertThat(enabled.status).as(enabled.raw).isEqualTo(200);
        if (verified) {
            jdbc.update("""
                    UPDATE host_profiles SET status = 'VERIFIED', activated_at = NOW(6), terms_accepted_at = NOW(6),
                           agreement_version = '2026-12-01' WHERE user_id = ?""", account.id);
        }
        return account;
    }

    private Account account() throws Exception {
        String email = "lister" + SEQ.incrementAndGet() + "-" + System.nanoTime() + "@evshare.test";
        Res registered = post("/api/v1/auth/register", Map.of("fullName", "Ravi Kumar", "email", email, "password",
                PASSWORD, "acceptTerms", true), null);
        assertThat(registered.status).as(registered.raw).isEqualTo(201);
        long id = registered.body.get("id").asLong();
        jdbc.update("UPDATE users SET status = 'ACTIVE', email_verified_at = NOW(6) WHERE id = ?", id);
        return new Account(id, email, login(email));
    }

    private Account admin() throws Exception {
        Account account = account();
        jdbc.update("INSERT INTO user_roles (user_id, role_id) SELECT ?, id FROM roles WHERE code = 'ADMIN'",
                account.id);
        return account;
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

    private static List<String> texts(List<JsonNode> nodes) {
        return nodes.stream().map(JsonNode::asString).toList();
    }

    private Res upload(String token, long chargerId, byte[] content) throws Exception {
        String boundary = "----evshare" + UUID.randomUUID();
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.writeBytes(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"photo.png\""
                + "\r\nContent-Type: application/octet-stream\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        body.writeBytes(content);
        body.writeBytes(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port
                        + "/api/v1/host/chargers/" + chargerId + "/photos"))
                .POST(HttpRequest.BodyPublishers.ofByteArray(body.toByteArray()))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .header("Authorization", "Bearer " + token).build();
        return toRes(client.send(request, HttpResponse.BodyHandlers.ofString()));
    }

    private HttpResponse<byte[]> download(String path, String token) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET()
                .header("Authorization", "Bearer " + token).build();
        return client.send(request, HttpResponse.BodyHandlers.ofByteArray());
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

    private Res delete(String path, String token) throws Exception {
        return send("DELETE", path, null, token);
    }

    private Res send(String method, String path, Object body, String token) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)))
                .header("Content-Type", "application/json");
        if (token != null) {
            builder.header("Authorization", "Bearer " + token);
        }
        return toRes(client.send(builder.build(), HttpResponse.BodyHandlers.ofString()));
    }

    private Res toRes(HttpResponse<String> response) {
        String raw = response.body() == null ? "" : response.body();
        JsonNode node = raw.isBlank() ? null : json.readTree(raw);
        return new Res(response.statusCode(), node, raw);
    }
}
