package com.evshare.charger;

import com.evshare.charger.PublicChargerSummary.ApproximateLocation;
import com.evshare.charger.PublicChargerSummary.NextAvailable;
import com.evshare.charger.PublicChargerSummary.Price;
import com.evshare.common.api.PageResponse;
import com.evshare.common.error.ApiException;
import com.evshare.connector.ConnectorTypeService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Public charger search and details (FR-SRCH-*, FR-DET-01/02).
 *
 * <p>Geography: a latitude/longitude box on the indexed public coordinates
 * ({@code ix_chargers_discovery}) narrows the rows, then MySQL's {@code ST_Distance_Sphere} gives
 * the real distance. Every position used or returned is the stored public one (200–500 m off), so
 * neither distances nor sorting reveal the exact site (BR-PRIV-03). The exact address is only
 * matched on its public parts: city, area and PIN code.
 *
 * <p>Availability depends on time zones and per-listing rules, so it is checked in Java for all
 * rows that passed the SQL filters, before paging; totals and pages stay correct.
 */
@Service
class ChargerDiscoveryService {

    /** Sphere radius used by ST_Distance_Sphere. */
    private static final double EARTH_RADIUS_M = 6_370_986;
    private static final String DISTANCE =
            "ST_Distance_Sphere(POINT(c.public_longitude, c.public_latitude), POINT(:longitude, :latitude))";
    private static final String FROM = ChargerRepository.DISCOVERABLE_FROM + """
             JOIN addresses a ON a.id = c.address_id
             JOIN charger_pricing p ON p.charger_id = c.id AND p.current_marker = 1
            """;

    private enum Sort {
        DISTANCE("asc"), PRICE("asc"), RATING("desc"), POWER("desc"), NEWEST("desc");

        private final String defaultDirection;

        Sort(String defaultDirection) {
            this.defaultDirection = defaultDirection;
        }

        /** {@code direction} is ASC or DESC; the id makes the order total, so pages never overlap. */
        String orderBy(String direction) {
            return switch (this) {
                case DISTANCE -> ChargerDiscoveryService.DISTANCE + " " + direction + ", c.id";
                case PRICE -> "p.hourly_rate " + direction + ", c.id";
                case RATING -> "c.average_rating IS NULL, c.average_rating " + direction + ", c.review_count DESC, c.id";
                case POWER -> "c.power_kw " + direction + ", c.id";
                case NEWEST -> "c.created_at " + direction + ", c.id " + direction;
            };
        }
    }

    private final NamedParameterJdbcTemplate jdbc;
    private final ChargerRepository chargers;
    private final ChargerImageRepository images;
    private final ChargerListingService listings;
    private final AmenityRepository amenities;
    private final ConnectorTypeService connectors;
    private final AvailabilityService availability;
    private final PlatformBookingSettings settings;

    ChargerDiscoveryService(NamedParameterJdbcTemplate jdbc, ChargerRepository chargers, ChargerImageRepository images,
                            ChargerListingService listings, AmenityRepository amenities,
                            ConnectorTypeService connectors, AvailabilityService availability,
                            PlatformBookingSettings settings) {
        this.jdbc = jdbc;
        this.chargers = chargers;
        this.images = images;
        this.listings = listings;
        this.amenities = amenities;
        this.connectors = connectors;
        this.availability = availability;
        this.settings = settings;
    }

    @Transactional(readOnly = true)
    PageResponse<PublicChargerSummary> nearby(ChargerSearchRequest r) {
        if (r.latitude() == null) {
            throw required("latitude");
        }
        return search(r);
    }

    @Transactional(readOnly = true)
    PageResponse<PublicChargerSummary> search(ChargerSearchRequest r) {
        MapSqlParameterSource params = new MapSqlParameterSource();
        String where = where(r, params);
        String orderBy = " ORDER BY " + orderBy(r);
        int page = r.page() == null ? 0 : r.page();
        int size = r.size() == null ? 20 : r.size();
        long offset = (long) page * size;

        List<Long> ids;
        long total;
        if (r.availableDate() == null) {
            total = jdbc.queryForObject("SELECT COUNT(*)" + FROM + where, params, Long.class);
            params.addValue("limit", size).addValue("offset", offset);
            ids = jdbc.queryForList("SELECT c.id" + FROM + where + orderBy + " LIMIT :limit OFFSET :offset", params,
                    Long.class);
        } else {
            List<Long> bookable = availability.filterBookable(
                    jdbc.queryForList("SELECT c.id" + FROM + where + orderBy, params, Long.class),
                    r.availableDate(), r.availableTime(), r.durationMinutes());
            total = bookable.size();
            ids = bookable.stream().skip(offset).limit(size).toList();
        }
        return new PageResponse<>(summaries(ids, r.latitude(), r.longitude(), availability.nextStarts(ids)), page, size, total,
                (int) ((total + size - 1) / size));
    }

    @Transactional(readOnly = true)
    PublicChargerDetail detail(long chargerId) {
        PublicChargerSummary s = summaries(List.of(chargerId), null, null, Map.of()).stream().findFirst()
                .orElseThrow(ChargerListingService::notFound);
        Charger c = chargers.findById(chargerId).orElseThrow(ChargerListingService::notFound);
        List<AmenityResponse> amenityList = amenities.findAllById(c.getAmenityIds()).stream()
                .sorted((a, b) -> Integer.compare(a.getSortOrder(), b.getSortOrder()))
                .map(AmenityResponse::of).toList();
        return new PublicChargerDetail(s.id(), s.name(), c.getDescription(), s.area(), s.city(), s.state(),
                s.approximateLocation(), s.propertyType(), s.chargerType(), s.connectorTypes(), s.powerKw(),
                c.getManufacturer(), c.getModel(), s.numberOfConnectors(), c.isTetheredCable(), c.getParkingType(),
                c.getParkingDetails(), c.getHouseRules(), amenityList, s.pricing(), s.averageRating(),
                s.reviewCount(), host(c.getHostProfileId()), c.getTimeZone(), settings.effective(c),
                images.findByChargerIdOrderBySortOrderAscIdAsc(chargerId).stream()
                        .sorted(Comparator.comparing(ChargerImage::isCover).reversed())
                        .map(ChargerImage::getId).toList());
    }

    /** A photo of a discoverable listing; photos of any other listing are {@code 404}. */
    @Transactional(readOnly = true)
    ChargerListingService.Photo photo(long chargerId, long photoId) {
        if (!chargers.isDiscoverable(chargerId)) {
            throw ChargerListingService.notFound();
        }
        return listings.photoOf(chargers.findById(chargerId).orElseThrow(ChargerListingService::notFound), photoId);
    }

    // ------------------------------------------------------------ filters

    private String where(ChargerSearchRequest r, MapSqlParameterSource params) {
        StringBuilder sql = new StringBuilder(ChargerRepository.DISCOVERABLE_WHERE);
        if (hasText(r.city())) {
            sql.append(" AND a.city = :city");
            params.addValue("city", r.city().trim());
        }
        if (hasText(r.area())) {
            sql.append(" AND a.locality LIKE :area ESCAPE '!'");
            params.addValue("area", "%" + r.area().trim().replaceAll("([!%_])", "!$1") + "%");
        }
        if (hasText(r.pinCode())) {
            sql.append(" AND a.postal_code = :pinCode");
            params.addValue("pinCode", r.pinCode());
        }
        near(r, sql, params);
        if (r.connectorType() != null && !r.connectorType().isEmpty()) {
            sql.append(" AND EXISTS (SELECT 1 FROM charger_connectors k WHERE k.charger_id = c.id"
                    + " AND k.connector_type IN (:connectors))");
            params.addValue("connectors", connectors.requireActive(r.connectorType(), "connectorType"));
        }
        if (r.chargerType() != null) {
            sql.append(" AND c.charger_type = :chargerType");
            params.addValue("chargerType", r.chargerType().name());
        }
        range(sql, params, "c.power_kw", r.minPowerKw(), r.maxPowerKw(), "minPowerKw", "maxPowerKw");
        range(sql, params, "p.hourly_rate", r.minPrice(), r.maxPrice(), "minPrice", "maxPrice");
        if (r.minRating() != null) {
            sql.append(" AND c.average_rating >= :minRating");
            params.addValue("minRating", r.minRating());
        }
        if (r.amenity() != null && !r.amenity().isEmpty()) {
            Set<Long> ids = amenityIds(r.amenity());
            sql.append(" AND (SELECT COUNT(*) FROM charger_amenities ca WHERE ca.charger_id = c.id"
                    + " AND ca.amenity_id IN (:amenities)) = :amenityCount");
            params.addValue("amenities", ids).addValue("amenityCount", ids.size());
        }
        availability(r, sql, params);
        return sql.toString();
    }

    private void near(ChargerSearchRequest r, StringBuilder sql, MapSqlParameterSource params) {
        if (r.latitude() == null && r.longitude() == null) {
            if (r.radiusKm() != null) {
                throw required("latitude");
            }
            return;
        }
        if (r.latitude() == null || r.longitude() == null) {
            throw required(r.latitude() == null ? "latitude" : "longitude");
        }
        int maxKm = settings.setting("search.max_radius_km", 50);
        if (r.radiusKm() != null && r.radiusKm().compareTo(BigDecimal.valueOf(maxKm)) > 0) {
            throw ApiException.invalidField("radiusKm", "OUT_OF_RANGE", "radiusKm must be between 1 and " + maxKm + ".");
        }
        double radiusM = 1000 * (r.radiusKm() != null ? r.radiusKm().doubleValue()
                : Math.min(maxKm, settings.setting("search.default_radius_km", 10)));
        params.addValue("latitude", r.latitude()).addValue("longitude", r.longitude()).addValue("radius", radiusM);

        // The box is slightly larger than the circle, so rounding never drops a match.
        double lat = r.latitude().doubleValue();
        double lng = r.longitude().doubleValue();
        double angle = radiusM / EARTH_RADIUS_M;
        double dLat = Math.toDegrees(angle) * 1.001;
        sql.append(" AND c.public_latitude BETWEEN :south AND :north");
        params.addValue("south", lat - dLat).addValue("north", lat + dLat);
        double ratio = Math.sin(angle) / Math.cos(Math.toRadians(lat));
        double dLng = ratio < 1 ? Math.toDegrees(Math.asin(ratio)) * 1.001 : 360;
        if (lng - dLng >= -180 && lng + dLng <= 180) { // else the circle crosses the date line or a pole
            sql.append(" AND c.public_longitude BETWEEN :west AND :east");
            params.addValue("west", lng - dLng).addValue("east", lng + dLng);
        }
        sql.append(" AND ").append(DISTANCE).append(" <= :radius");
    }

    private static void range(StringBuilder sql, MapSqlParameterSource params, String column, BigDecimal min,
                              BigDecimal max, String minField, String maxField) {
        if (min != null && max != null && min.compareTo(max) > 0) {
            throw ApiException.invalidField(maxField, "INVALID_RANGE", maxField + " must not be below " + minField + ".");
        }
        if (min != null) {
            sql.append(" AND ").append(column).append(" >= :").append(minField);
            params.addValue(minField, min);
        }
        if (max != null) {
            sql.append(" AND ").append(column).append(" <= :").append(maxField);
            params.addValue(maxField, max);
        }
    }

    /** Validates the availability filter and drops listings that are closed on that weekday. */
    private void availability(ChargerSearchRequest r, StringBuilder sql, MapSqlParameterSource params) {
        LocalDate date = r.availableDate();
        if (date == null) {
            if (r.availableTime() != null || r.durationMinutes() != null) {
                throw required("availableDate");
            }
            return;
        }
        availability.requireNearDate(date, "availableDate");
        if (r.availableTime() != null && r.availableTime().toNanoOfDay() % ChargerAvailability.SLOT.toNanos() != 0) {
            throw ApiException.invalidField("availableTime", "INVALID_TIME_STEP", "Use a time on the hour or half hour.");
        }
        if (r.durationMinutes() != null && r.durationMinutes() % WeeklyWindow.SLOT_MINUTES != 0) {
            throw ApiException.invalidField("durationMinutes", "INVALID_TIME_STEP", "Use a multiple of 30 minutes.");
        }
        sql.append(" AND EXISTS (SELECT 1 FROM availability_rules w WHERE w.charger_id = c.id"
                + " AND w.day_of_week = :weekday)");
        params.addValue("weekday", date.getDayOfWeek().getValue());
    }

    private Set<Long> amenityIds(List<String> codes) {
        Map<String, Long> active = amenities.findByActiveTrueOrderBySortOrderAscCodeAsc().stream()
                .collect(Collectors.toMap(Amenity::getCode, Amenity::getId));
        Set<Long> ids = new TreeSet<>();
        for (String code : codes) {
            Long id = active.get(code.trim().toUpperCase(Locale.ROOT));
            if (id == null) {
                throw ApiException.invalidField("amenity", "INVALID_AMENITY",
                        "Unknown amenity. See GET /api/v1/public/amenities.");
            }
            ids.add(id);
        }
        return ids;
    }

    private static String orderBy(ChargerSearchRequest r) {
        if (!hasText(r.sort())) {
            return r.latitude() != null ? Sort.DISTANCE.orderBy("ASC") : Sort.NEWEST.orderBy("DESC");
        }
        String[] parts = r.sort().trim().toLowerCase(Locale.ROOT).split(",", -1);
        Sort sort = Arrays.stream(Sort.values()).filter(s -> s.name().toLowerCase(Locale.ROOT).equals(parts[0]))
                .findFirst().orElse(null);
        String direction = parts.length == 1 && sort != null ? sort.defaultDirection : parts[parts.length - 1];
        if (sort == null || parts.length > 2 || !Set.of("asc", "desc").contains(direction)) {
            throw ApiException.invalidField("sort", "INVALID_SORT",
                    "Sort by distance, price, rating, power or newest, optionally followed by ,asc or ,desc.");
        }
        if (sort == Sort.DISTANCE && r.latitude() == null) {
            throw required("latitude");
        }
        return sort.orderBy(direction.toUpperCase(Locale.ROOT));
    }

    // ------------------------------------------------------------ rows

    /** Rows of the discoverable listings among {@code ids}, in that order. */
    private List<PublicChargerSummary> summaries(List<Long> ids, BigDecimal latitude, BigDecimal longitude,
                                                 Map<Long, NextAvailable> nextStarts) {
        if (ids.isEmpty()) {
            return List.of();
        }
        MapSqlParameterSource params = new MapSqlParameterSource("ids", ids)
                .addValue("latitude", latitude).addValue("longitude", longitude);
        Map<Long, PublicChargerSummary> rows = jdbc.query("""
                SELECT c.id, c.title, a.locality, a.city, a.state_region, c.public_latitude, c.public_longitude,
                       c.property_type, c.charger_type, c.power_kw, c.connector_count, c.average_rating, c.review_count,
                       p.currency, p.hourly_rate, p.minimum_price,
                       (SELECT GROUP_CONCAT(k.connector_type ORDER BY k.connector_type)
                          FROM charger_connectors k WHERE k.charger_id = c.id) AS connectors,
                       (SELECT GROUP_CONCAT(m.code ORDER BY m.sort_order, m.code)
                          FROM charger_amenities ca JOIN amenities m ON m.id = ca.amenity_id
                         WHERE ca.charger_id = c.id) AS amenities,
                       (SELECT i.id FROM charger_images i WHERE i.charger_id = c.id
                         ORDER BY i.is_cover DESC, i.sort_order, i.id LIMIT 1) AS cover_photo_id,
                """ + (latitude == null ? "NULL" : DISTANCE) + " AS distance_m" + FROM
                        + ChargerRepository.DISCOVERABLE_WHERE + " AND c.id IN (:ids)", params,
                (rs, i) -> summary(rs, nextStarts)).stream().collect(Collectors.toMap(PublicChargerSummary::id, Function.identity()));
        return ids.stream().map(rows::get).filter(Objects::nonNull).toList();
    }

    private static PublicChargerSummary summary(ResultSet rs, Map<Long, NextAvailable> nextStarts)
            throws SQLException {
        BigDecimal metres = rs.getBigDecimal("distance_m");
        return new PublicChargerSummary(rs.getLong("id"), rs.getString("title"), rs.getString("locality"),
                rs.getString("city"), rs.getString("state_region"),
                new ApproximateLocation(rs.getBigDecimal("public_latitude"), rs.getBigDecimal("public_longitude"),
                        (int) PublicLocation.MAX_OFFSET_M),
                metres == null ? null : metres.movePointLeft(3).setScale(1, RoundingMode.HALF_UP),
                PropertyType.valueOf(rs.getString("property_type")), ChargerType.valueOf(rs.getString("charger_type")),
                codes(rs.getString("connectors")), rs.getBigDecimal("power_kw"), rs.getInt("connector_count"),
                new Price(rs.getString("currency"), rs.getBigDecimal("hourly_rate"), rs.getBigDecimal("minimum_price")),
                rs.getBigDecimal("average_rating"), rs.getInt("review_count"), codes(rs.getString("amenities")),
                rs.getObject("cover_photo_id", Long.class), nextStarts.get(rs.getLong("id")));
    }

    private PublicChargerDetail.Host host(long hostProfileId) {
        return jdbc.queryForObject("""
                SELECT h.display_name, u.created_at FROM host_profiles h JOIN users u ON u.id = h.user_id
                 WHERE h.id = :id""", Map.of("id", hostProfileId), (rs, i) -> new PublicChargerDetail.Host(
                rs.getString(1), rs.getObject(2, LocalDateTime.class).toLocalDate()));
    }

    private static List<String> codes(String joined) {
        return joined == null ? List.of() : List.of(joined.split(","));
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static ApiException required(String field) {
        return ApiException.invalidField(field, "REQUIRED", field + " is required for this search.");
    }
}
