package com.evshare.charger;

import static org.assertj.core.api.Assertions.assertThat;

import com.evshare.storage.FileStorage;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.sql.Statement;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Public charger discovery against MySQL 8.4: every filter, sorting, paging, availability,
 * which listings are visible, and that nothing private is returned or can be searched.
 * Listings are written with SQL; private values contain the marker SECRET. Skipped without Docker.
 *
 * <p>Distances from the city centre (12.9716, 77.5946): Indiranagar 4.9 km, Koramangala 5.2 km,
 * Whitefield 16.8 km; Pune is far away.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
class ChargerDiscoveryIT {

    static final String CENTRE = "latitude=12.9716&longitude=77.5946";
    static final ZoneId IST = ZoneId.of("Asia/Kolkata");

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

    @Autowired
    FileStorage storage;

    final JsonMapper json = JsonMapper.builder().build();
    final HttpClient client = HttpClient.newHttpClient();
    /** Three days ahead: inside every booking window, after every notice. */
    final LocalDate day = LocalDate.now(IST).plusDays(3);

    long hostUser;
    long host;
    long indiranagar;
    long koramangala;
    long whitefield;
    long pune;

    @BeforeEach
    void listings() {
        for (String table : List.of("booking_holds", "bookings", "vehicles", "charger_pricing", "chargers", "addresses",
                "host_profiles")) {
            jdbc.update("DELETE FROM " + table);
        }
        hostUser = user();
        host = insert("INSERT INTO host_profiles (user_id, display_name, status, activated_at, terms_accepted_at,"
                + " agreement_version) VALUES (?, 'Priya', 'VERIFIED', NOW(6), NOW(6), '2026-12-01')", hostUser);
        indiranagar = charger("Indiranagar", "Bengaluru", "560038", "12.974300", "77.639600", "AC", "7.4", "80.00",
                "4.50", List.of("TYPE_2"), List.of("WIFI", "CCTV"));
        koramangala = charger("Koramangala 5th Block", "Bengaluru", "560034", "12.935200", "77.624500", "DC", "30.0",
                "300.00", "3.90", List.of("CCS2", "CHADEMO"), List.of("CCTV"));
        whitefield = charger("Whitefield", "Bengaluru", "560066", "12.969800", "77.750000", "AC", "3.3", "40.00", null,
                List.of("DOMESTIC_SOCKET"), List.of());
        pune = charger("Koregaon Park", "Pune", "411001", "18.538400", "73.891500", "AC", "11.0", "120.00", "4.80",
                List.of("TYPE_2"), List.of("WIFI"));
        for (long id : List.of(indiranagar, whitefield, pune)) {
            windows(id, 480, 1200);
        }
        windows(koramangala, 0, 1440);
    }

    // ------------------------------------------------------------ filters

    /** I = Indiranagar, K = Koramangala, W = Whitefield, P = Pune, in the expected order. */
    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource(delimiter = '|', emptyValue = "", value = {
            "city=bengaluru&sort=price                        | W I K",
            "city=Bengal                                      | ''",
            "area=koramangala                                 | K",
            "area=KORE                                        | P",
            "area=%25                                         | ''",
            "area=_                                           | ''",
            "pinCode=560038                                   | I",
            "latitude=12.9716&longitude=77.5946               | I K",
            "latitude=12.9716&longitude=77.5946&radiusKm=5    | I",
            "latitude=12.9716&longitude=77.5946&radiusKm=50   | I K W",
            "latitude=12.9716&longitude=77.5946&radiusKm=50&sort=distance,desc | W K I",
            "connectorType=TYPE_2&sort=price                  | I P",
            "connectorType=ccs2&connectorType=DOMESTIC_SOCKET&sort=price | W K",
            "connectorType=CCS2,CHADEMO                       | K",
            "chargerType=DC                                   | K",
            "minPowerKw=7.4&maxPowerKw=11&sort=power,asc      | I P",
            "minPrice=80&maxPrice=120&sort=price,desc         | P I",
            "minRating=4.5&sort=rating                        | P I",
            "sort=rating                                      | P I K W",
            "sort=rating,asc                                  | K I P W",
            "sort=power                                       | K P I W",
            "amenity=CCTV&sort=price                          | I K",
            "amenity=CCTV&amenity=wifi                        | I",
            "city=Bengaluru&chargerType=AC&maxPrice=50        | W",
            "city=&area=&sort=newest,asc                      | I K W P"})
    void filtersAndSorting(String query, String expected) throws Exception {
        for (String path : List.of("/api/v1/chargers", "/api/v1/chargers/search")) {
            Res res = get(path + "?" + query);
            assertThat(res.status).as(res.raw).isEqualTo(200);
            assertThat(letters(res)).isEqualTo(expected);
            assertThat(res.body.get("totalItems").asInt()).isEqualTo(expected.replace(" ", "").length());
        }
    }

    @Test
    void nearbyNeedsCoordinatesAndReturnsRoundedDistances() throws Exception {
        Res res = get("/api/v1/chargers/nearby?" + CENTRE);
        assertThat(letters(res)).isEqualTo("I K");
        JsonNode nearest = res.body.get("items").get(0);
        assertThat(nearest.get("distanceKm").decimalValue()).isEqualByComparingTo("4.9");
        assertThat(nearest.get("approximateLocation").get("latitude").decimalValue()).isEqualByComparingTo("12.9743");
        assertThat(nearest.get("approximateLocation").get("radiusMeters").asInt()).isEqualTo(500);
        assertThat(nearest.get("connectorTypes").get(0).asString()).isEqualTo("TYPE_2");
        assertThat(nearest.get("pricing").get("hourlyRate").decimalValue()).isEqualByComparingTo("80");
        assertThat(nearest.get("amenities").size()).isEqualTo(2);
        assertThat(get("/api/v1/chargers/nearby").raw).contains("latitude").contains("REQUIRED");
        assertThat(get("/api/v1/chargers").body.get("items").get(0).has("distanceKm")).isFalse();
        // Date line and poles: no error, no false matches.
        assertThat(letters(get("/api/v1/chargers/nearby?latitude=0&longitude=180"))).isEmpty();
        assertThat(letters(get("/api/v1/chargers/nearby?latitude=90&longitude=0"))).isEmpty();
    }

    @Test
    void pagesDoNotOverlapAndCountEverything() throws Exception {
        Res first = get("/api/v1/chargers?sort=price&size=3");
        Res second = get("/api/v1/chargers?sort=price&size=3&page=1");
        assertThat(letters(first)).isEqualTo("W I P");
        assertThat(letters(second)).isEqualTo("K");
        assertThat(second.body.get("totalItems").asInt()).isEqualTo(4);
        assertThat(second.body.get("totalPages").asInt()).isEqualTo(2);
        assertThat(letters(get("/api/v1/chargers?size=3&page=100000"))).isEmpty();
        // The availability filter is applied before paging.
        String query = "/api/v1/chargers?sort=price&size=1&availableDate=" + day + "&availableTime=21:00";
        Res filtered = get(query);
        assertThat(letters(filtered)).isEqualTo("K");
        assertThat(filtered.body.get("totalItems").asInt()).isEqualTo(1);
        assertThat(letters(get(query + "&page=1"))).isEmpty();
    }

    @ParameterizedTest(name = "{0} → {1} {2}")
    @CsvSource({
            "latitude=12.9, longitude, REQUIRED",
            "radiusKm=5, latitude, REQUIRED",
            "sort=distance, latitude, REQUIRED",
            "latitude=12.9&longitude=77.5&radiusKm=50.01, radiusKm, OUT_OF_RANGE",
            "sort=address, sort, INVALID_SORT",
            "'sort=price,sideways', sort, INVALID_SORT",
            "connectorType=PLUG, connectorType, INVALID_CONNECTOR_TYPE",
            "amenity=POOL, amenity, INVALID_AMENITY",
            "minPrice=10&maxPrice=5, maxPrice, INVALID_RANGE",
            "minPowerKw=10&maxPowerKw=5, maxPowerKw, INVALID_RANGE",
            "availableTime=10:00, availableDate, REQUIRED",
            "durationMinutes=60, availableDate, REQUIRED",
            "availableDate=+999999999-12-31, availableDate, INVALID"})
    void invalidCombinationsAre400(String query, String field, String code) throws Exception {
        Res res = get("/api/v1/chargers/search?" + query.replace("+", "%2B"));
        assertThat(res.status).as(res.raw).isEqualTo(400);
        assertThat(res.body.get("fieldErrors").get(0).get("field").asString()).isEqualTo(field);
        assertThat(res.body.get("fieldErrors").get(0).get("code").asString()).startsWith(code);
    }

    // ------------------------------------------------------------ availability

    @Test
    void availabilityFilterFollowsWindowsRulesBlocksClosureAndBookings() throws Exception {
        String all = "/api/v1/chargers?city=Bengaluru&sort=price&availableDate=" + day;
        assertThat(letters(get(all))).isEqualTo("W I K");
        assertThat(letters(get(all + "&availableTime=10:00&durationMinutes=120"))).isEqualTo("W I K");
        assertThat(letters(get(all + "&availableTime=19:00&durationMinutes=120"))).as("closes at 20:00").isEqualTo("K");
        assertThat(letters(get(all + "&availableTime=23:00&durationMinutes=120"))).as("past midnight").isEqualTo("K");
        assertThat(get(all + "&availableTime=10:15").raw).contains("INVALID_TIME_STEP");
        assertThat(letters(get("/api/v1/chargers?availableDate=" + day.plusDays(60)))).as("too far ahead").isEmpty();
        assertThat(letters(get("/api/v1/chargers?availableDate=" + day.minusDays(10)))).as("past").isEmpty();

        // Whitefield only takes long bookings, Indiranagar is booked 10–12, Koramangala closes from noon.
        jdbc.update("UPDATE chargers SET min_booking_minutes = 180 WHERE id = ?", whitefield);
        booking(indiranagar, day + "T10:00", day + "T12:00", "CONFIRMED");
        jdbc.update("UPDATE chargers SET closed_from = ? WHERE id = ?", utc(day + "T12:00"), koramangala);
        assertThat(letters(get(all + "&availableTime=11:00&durationMinutes=60"))).isEqualTo("K");
        assertThat(letters(get(all + "&availableTime=12:00&durationMinutes=60"))).isEqualTo("I");
        assertThat(letters(get(all + "&durationMinutes=60"))).as("any start that day").isEqualTo("I K");
        assertThat(letters(get(all + "&durationMinutes=480"))).as("8 h: Indiranagar 12–20").isEqualTo("W I K");
        assertThat(letters(get(all + "&durationMinutes=600"))).as("10 h").isEqualTo("W K");

        // A whole-day block removes the listing; an unpaid hold counts only until it expires.
        jdbc.update("INSERT INTO charger_blocked_periods (charger_id, block_type, start_at, end_at, reason,"
                + " created_by_user_id) VALUES (?, 'HOLIDAY', ?, ?, 'SECRET family event', ?)", whitefield,
                utc(day + "T00:00"), utc(day.plusDays(1) + "T00:00"), hostUser);
        assertThat(letters(get(all))).isEqualTo("I K");
        long held = booking(indiranagar, day + "T12:00", day + "T20:00", "PENDING_PAYMENT");
        long hold = insert("INSERT INTO booking_holds (booking_id, created_at, expires_at)"
                + " VALUES (?, NOW(6) - INTERVAL 1 HOUR, NOW(6) + INTERVAL 10 MINUTE)", held);
        assertThat(letters(get(all + "&availableTime=12:00"))).isEmpty();
        jdbc.update("UPDATE booking_holds SET expires_at = NOW(6) - INTERVAL 1 MINUTE WHERE id = ?", hold);
        assertThat(letters(get(all + "&availableTime=12:00"))).isEqualTo("I");
    }

    @Test
    void weekdaysAreTheListingsOwn() throws Exception {
        DayOfWeek weekday = day.getDayOfWeek();
        jdbc.update("DELETE FROM availability_rules WHERE day_of_week <> ?", weekday.getValue());
        assertThat(letters(get("/api/v1/chargers?sort=price&availableDate=" + day))).isEqualTo("W I P K");
        assertThat(letters(get("/api/v1/chargers?availableDate=" + day.plusDays(1)))).isEmpty();
    }

    @Test
    void availabilityListsBookableStartsWithoutPrivateReasons() throws Exception {
        booking(indiranagar, day + "T10:00", day + "T12:00", "CONFIRMED");
        jdbc.update("INSERT INTO charger_blocked_periods (charger_id, block_type, start_at, end_at, reason,"
                + " created_by_user_id) VALUES (?, 'BLOCKED', ?, ?, 'SECRET doctor visit', ?)", indiranagar,
                utc(day + "T18:00"), utc(day + "T20:00"), hostUser);
        Res res = get("/api/v1/chargers/" + indiranagar + "/availability?from=" + day + "&days=2");
        assertThat(res.status).as(res.raw).isEqualTo(200);
        assertThat(res.raw).doesNotContain("SECRET", "EVS-", "reason");
        assertThat(res.body.get("timeZone").asString()).isEqualTo("Asia/Kolkata");
        assertThat(res.body.get("days").size()).isEqualTo(2);
        JsonNode slots = res.body.get("days").get(0).get("slots");
        // 08:00–09:30 and 12:00–17:30.
        assertThat(slots.size()).isEqualTo(4 + 12);
        assertThat(slots.get(0).get("localStart").asString()).startsWith(day + "T08:00");
        assertThat(slots.get(0).get("startAt").asString()).isEqualTo(day + "T02:30:00Z");
        assertThat(slots.get(0).get("maxDurationMinutes").asInt()).isEqualTo(120);
        assertThat(slots.get(4).get("localStart").asString()).startsWith(day + "T12:00");
        assertThat(slots.get(4).get("maxDurationMinutes").asInt()).isEqualTo(360);
        assertThat(get("/api/v1/chargers/" + indiranagar + "/availability").body.get("days").size()).isEqualTo(7);
        assertThat(get("/api/v1/chargers/" + indiranagar + "/availability?from=1990-01-01").status).isEqualTo(400);
    }

    // ------------------------------------------------------------ visibility and privacy

    @ParameterizedTest
    @EnumSource(value = ChargerStatus.class, names = "PUBLISHED", mode = EnumSource.Mode.EXCLUDE)
    void onlyPublishedListingsAreVisible(ChargerStatus status) throws Exception {
        jdbc.update("UPDATE chargers SET status = ?, published = FALSE, rejection_reason = 'x', suspension_reason = 'x',"
                + " archived_at = IF(? = 'ARCHIVED', NOW(6), NULL) WHERE id = ?", status.name(), status.name(),
                indiranagar);
        assertHidden(indiranagar, "K W P");
    }

    @ParameterizedTest
    @ValueSource(strings = {"UPDATE host_profiles SET status = 'SUSPENDED', suspended_at = NOW(6)",
            "UPDATE users SET status = 'SUSPENDED' WHERE id IN (SELECT user_id FROM host_profiles)"})
    void listingsOfSuspendedHostsAreHidden(String suspend) throws Exception {
        jdbc.update(suspend);
        assertHidden(indiranagar, "");
    }

    @Test
    void privateDetailsAreNeitherReturnedNorSearchable() throws Exception {
        for (String path : List.of("", "/search?" + CENTRE, "/nearby?" + CENTRE, "/" + indiranagar,
                "/" + indiranagar + "/availability")) {
            Res res = get("/api/v1/chargers" + path);
            assertThat(res.status).as(res.raw).isEqualTo(200);
            assertThat(res.raw).as(path).doesNotContain("SECRET", "560038", "12.9999", "77.1111", "addressLine",
                    "landmark", "pinCode", "postalCode", "accessInstructions", "phone", "email", "userId", "addressId");
        }
        assertThat(letters(get("/api/v1/chargers?area=SECRET"))).isEmpty();
        assertThat(letters(get("/api/v1/chargers?city=SECRET"))).isEmpty();
        // The exact position (12.9999, 77.1111) is 57 km from the public one: searching there finds nothing.
        assertThat(letters(get("/api/v1/chargers/nearby?latitude=12.9999&longitude=77.1111&radiusKm=10"))).isEmpty();
    }

    @Test
    void detailShowsPublicFieldsOnly() throws Exception {
        Res res = get("/api/v1/chargers/" + indiranagar);
        assertThat(res.status).as(res.raw).isEqualTo(200);
        assertThat(res.body.propertyNames()).containsExactlyInAnyOrder("id", "name", "description", "area", "city",
                "state", "approximateLocation", "propertyType", "chargerType", "connectorTypes", "powerKw",
                "numberOfConnectors", "tetheredCable", "parkingType", "houseRules", "amenities", "pricing",
                "averageRating", "reviewCount", "host", "timeZone", "bookingRules", "photoIds");
        assertThat(res.body.get("area").asString()).isEqualTo("Indiranagar");
        assertThat(res.body.get("host").get("displayName").asString()).isEqualTo("Priya");
        assertThat(res.body.get("host").get("memberSince").asString()).matches("\\d{4}-\\d{2}-\\d{2}");
        assertThat(res.body.get("amenities").get(0).get("code").asString()).isEqualTo("CCTV");
        assertThat(get("/api/v1/chargers/999999").status).isEqualTo(404);
    }

    @Test
    void photosArePublicOnlyWhileTheListingIs() throws Exception {
        long second = photo(indiranagar, 1, false);
        long cover = photo(indiranagar, 2, true);
        assertThat(get("/api/v1/chargers?area=Indiranagar").body.get("items").get(0).get("coverPhotoId").asLong())
                .isEqualTo(cover);
        assertThat(get("/api/v1/chargers?area=Whitefield").body.get("items").get(0).has("coverPhotoId")).isFalse();
        JsonNode ids = get("/api/v1/chargers/" + indiranagar).body.get("photoIds");
        assertThat(ids.valueStream().map(JsonNode::asLong).toList()).containsExactly(cover, second);

        HttpResponse<byte[]> image = image(indiranagar, cover);
        assertThat(image.statusCode()).isEqualTo(200);
        assertThat(image.headers().firstValue("Content-Type")).hasValue("image/jpeg");
        assertThat(image.headers().firstValue("Cache-Control")).hasValue("max-age=3600, public");
        assertThat(image.headers().firstValue("X-Content-Type-Options")).hasValue("nosniff");
        assertThat(image.body()).isEqualTo(new byte[] {1, 2, 3});

        assertThat(image(pune, cover).statusCode()).as("another listing's photo").isEqualTo(404);
        jdbc.update("UPDATE chargers SET status = 'PAUSED', published = FALSE WHERE id = ?", indiranagar);
        assertThat(image(indiranagar, cover).statusCode()).isEqualTo(404);
    }

    @Test
    void resultsCarryTheNextBookableStart() throws Exception {
        LocalDate tomorrow = LocalDate.now(IST).plusDays(1);
        // Indiranagar: closed until tomorrow noon, booked 12–14. Whitefield: closed without an end.
        jdbc.update("UPDATE chargers SET closed_from = ?, closed_until = ? WHERE id = ?",
                utc(tomorrow.minusDays(3) + "T00:00"), utc(tomorrow + "T12:00"), indiranagar);
        booking(indiranagar, tomorrow + "T12:00", tomorrow + "T14:00", "CONFIRMED");
        jdbc.update("UPDATE chargers SET closed_from = ? WHERE id = ?", utc(tomorrow.minusDays(3) + "T00:00"),
                whitefield);
        JsonNode items = get("/api/v1/chargers?city=Bengaluru&chargerType=AC&sort=price").body.get("items");
        assertThat(items.get(0).has("nextAvailable")).as("Whitefield").isFalse();
        JsonNode next = items.get(1).get("nextAvailable");
        assertThat(next.get("localStart").asString()).startsWith(tomorrow + "T14:00");
        assertThat(next.get("startAt").asString()).isEqualTo(tomorrow + "T08:30:00Z");
        assertThat(next.get("timeZone").asString()).isEqualTo("Asia/Kolkata");
    }

    private void assertHidden(long id, String visible) throws Exception {
        assertThat(letters(get("/api/v1/chargers?sort=newest,asc"))).isEqualTo(visible);
        assertThat(letters(get("/api/v1/chargers/search?pinCode=560038"))).isEmpty();
        assertThat(letters(get("/api/v1/chargers/nearby?latitude=12.9743&longitude=77.6396&radiusKm=1"))).isEmpty();
        assertThat(letters(get("/api/v1/chargers?pinCode=560038&availableDate=" + day))).isEmpty();
        assertThat(get("/api/v1/chargers/" + id).status).isEqualTo(404);
        assertThat(get("/api/v1/chargers/" + id + "/availability").status).isEqualTo(404);
    }

    // ------------------------------------------------------------ helpers

    private String letters(Res res) {
        assertThat(res.status).as(res.raw).isEqualTo(200);
        Map<Long, String> names = Map.of(indiranagar, "I", koramangala, "K", whitefield, "W", pune, "P");
        return String.join(" ", res.body.get("items").valueStream().map(i -> names.get(i.get("id").asLong())).toList());
    }

    private long user() {
        return insert("INSERT INTO users (email, status) VALUES (?, 'ACTIVE')", UUID.randomUUID() + "@evshare.test");
    }

    private long charger(String area, String city, String pin, String lat, String lng, String type, String kw,
                         String price, String rating, List<String> connectors, List<String> amenities) {
        long address = insert("INSERT INTO addresses (user_id, address_type, line1, line2, landmark, locality, city,"
                + " state_region, postal_code, latitude, longitude) VALUES (?, 'CHARGER_SITE', 'SECRET line 1',"
                + " 'SECRET line 2', 'SECRET landmark', ?, ?, 'State', ?, 12.9999, 77.1111)", hostUser, area, city, pin);
        long id = insert("INSERT INTO chargers (host_profile_id, address_id, title, description, property_type,"
                + " charger_type, power_kw, parking_type, access_instructions, house_rules, public_latitude,"
                + " public_longitude, status, published, average_rating, review_count) VALUES (?, ?, 'Home charger',"
                + " 'Wall box', 'HOUSE', ?, ?, 'DRIVEWAY', 'SECRET gate code', 'No smoking', ?, ?, 'PUBLISHED', TRUE, ?,"
                + " ?)", host, address, type, kw, lat, lng, rating, rating == null ? 0 : 3);
        connectors.forEach(c -> jdbc.update("INSERT INTO charger_connectors (charger_id, connector_type) VALUES (?, ?)",
                id, c));
        amenities.forEach(a -> jdbc.update("INSERT INTO charger_amenities (charger_id, amenity_id)"
                + " SELECT ?, id FROM amenities WHERE code = ?", id, a));
        // An old price must not be used.
        jdbc.update("INSERT INTO charger_pricing (charger_id, hourly_rate, effective_from, effective_to)"
                + " VALUES (?, 1.00, '2026-01-01', '2026-06-01')", id);
        jdbc.update("INSERT INTO charger_pricing (charger_id, hourly_rate, effective_from) VALUES (?, ?, '2026-06-01')",
                id, price);
        return id;
    }

    private long photo(long chargerId, int order, boolean cover) {
        String key = "charger-photos/" + chargerId + "/" + UUID.randomUUID() + ".jpg";
        storage.save(key, new byte[] {1, 2, 3});
        return insert("INSERT INTO charger_images (charger_id, storage_key, content_type, width_px, height_px,"
                + " size_bytes, sort_order, is_cover) VALUES (?, ?, 'image/jpeg', 800, 600, 3, ?, ?)", chargerId, key,
                order, cover);
    }

    private HttpResponse<byte[]> image(long chargerId, long photoId) throws Exception {
        return client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/chargers/" + chargerId
                + "/photos/" + photoId)).build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    private void windows(long chargerId, int start, int end) {
        for (int d = 1; d <= 7; d++) {
            jdbc.update("INSERT INTO availability_rules (charger_id, day_of_week, start_minute, end_minute)"
                    + " VALUES (?, ?, ?, ?)", chargerId, d, start, end);
        }
    }

    private long booking(long chargerId, String localStart, String localEnd, String status) {
        long driver = user();
        long vehicle = insert("INSERT INTO vehicles (user_id, make, model) VALUES (?, 'Tata', 'Nexon EV')", driver);
        return insert("""
                INSERT INTO bookings (reference, charger_id, driver_user_id, vehicle_id, connector_type, vehicle_label,
                                      start_at, end_at, status, currency, total_amount, charger_pricing_id,
                                      commission_rule_id, cancel_full_refund_min_hours, cancel_partial_refund_min_hours,
                                      cancel_partial_refund_percent, idempotency_key)
                SELECT ?, ?, ?, ?, 'TYPE_2', 'Tata Nexon EV', ?, ?, ?, 'INR', 160.00, p.id, r.id, 24, 2, 50.00, UUID()
                  FROM charger_pricing p JOIN commission_rules r ON r.scope = 'GLOBAL' AND r.effective_to IS NULL
                 WHERE p.charger_id = ? AND p.effective_to IS NULL""",
                "EVS-" + (status.equals("CONFIRMED") ? "CNFRMD" : "PENDNG"), chargerId, driver, vehicle, utc(localStart),
                utc(localEnd), status, chargerId);
    }

    private static LocalDateTime utc(String istDateTime) {
        return LocalDateTime.parse(istDateTime).atZone(IST).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
    }

    private long insert(String sql, Object... args) {
        GeneratedKeyHolder key = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            for (int i = 0; i < args.length; i++) {
                statement.setObject(i + 1, args[i]);
            }
            return statement;
        }, key);
        return key.getKey().longValue();
    }

    record Res(int status, JsonNode body, String raw) {
    }

    private Res get(String path) throws Exception {
        HttpResponse<String> response = client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .build(), HttpResponse.BodyHandlers.ofString());
        return new Res(response.statusCode(), json.readTree(response.body()), response.body());
    }
}
