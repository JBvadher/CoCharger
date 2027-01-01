package com.evshare.booking;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Booking limits and the cancellation policy from {@code system_settings} (admin-editable, read per use). */
@Component
class BookingSettings {

    private final JdbcTemplate jdbc;

    BookingSettings(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    Values load() {
        Map<String, String> v = new HashMap<>();
        jdbc.query("SELECT setting_key, setting_value FROM system_settings"
                + " WHERE setting_key LIKE 'booking.%' OR setting_key LIKE 'cancellation.%'",
                rs -> {
                    v.put(rs.getString(1), rs.getString(2).trim());
                });
        return new Values(
                Duration.ofMinutes(Integer.parseInt(v.getOrDefault("booking.hold_minutes", "10"))),
                Integer.parseInt(v.getOrDefault("booking.max_pending_per_driver", "3")),
                Integer.parseInt(v.getOrDefault("booking.max_overlapping_confirmed", "2")),
                new CancellationPolicy(
                        Integer.parseInt(v.getOrDefault("cancellation.full_refund_min_hours", "24")),
                        Integer.parseInt(v.getOrDefault("cancellation.partial_refund_min_hours", "2")),
                        new BigDecimal(v.getOrDefault("cancellation.partial_refund_percent", "50.00"))
                                .setScale(2, RoundingMode.HALF_UP)));
    }

    record Values(Duration hold, int maxPending, int maxOverlapping, CancellationPolicy policy) {
    }
}
