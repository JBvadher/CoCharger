package com.evshare.charger;

import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Platform booking limits from {@code system_settings} (admin-editable, read on every use):
 * {@code booking.min_duration_minutes}, {@code booking.max_duration_minutes},
 * {@code booking.horizon_days} and {@code booking.min_lead_minutes}. A listing may only narrow
 * these: longer minimum, shorter maximum, shorter advance window, longer notice. Falls back to
 * the documented defaults (30 min, 12 h, 30 days, 30 min) when a row is missing or invalid.
 */
@Component
class PlatformBookingSettings {

    /** Longest minimum notice a host may ask for (14 days). */
    static final int MAX_NOTICE_MINUTES = 20_160;

    private final JdbcTemplate jdbc;

    PlatformBookingSettings(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The platform limits themselves (what a listing gets when it sets nothing). */
    BookingRules platform() {
        int min = setting("booking.min_duration_minutes", 30);
        int max = Math.max(min, setting("booking.max_duration_minutes", 720));
        return new BookingRules(min, max, setting("booking.horizon_days", 30), setting("booking.min_lead_minutes", 30));
    }

    /** A listing's effective rules: its own values, kept inside the current platform limits. */
    BookingRules effective(Charger c) {
        return effective(platform(), c);
    }

    /** As above with platform limits that were already read (for many listings at once). */
    static BookingRules effective(BookingRules platform, Charger c) {
        return effective(platform, c.getMinBookingMinutes(), c.getMaxBookingMinutes(), c.getAdvanceBookingDays(),
                c.getMinNoticeMinutes());
    }

    static BookingRules effective(BookingRules p, Integer min, Integer max, Integer days, Integer notice) {
        int effectiveMin = min == null ? p.minDurationMinutes()
                : Math.clamp(min, p.minDurationMinutes(), p.maxDurationMinutes());
        int effectiveMax = max == null ? p.maxDurationMinutes()
                : Math.clamp(max, effectiveMin, p.maxDurationMinutes());
        int effectiveDays = days == null ? p.advanceBookingDays() : Math.clamp(days, 1, p.advanceBookingDays());
        int effectiveNotice = notice == null ? p.minNoticeMinutes() : Math.max(notice, p.minNoticeMinutes());
        return new BookingRules(effectiveMin, effectiveMax, effectiveDays, effectiveNotice);
    }

    /** Integer setting, or {@code fallback} when the row is missing or not a positive number. */
    int setting(String key, int fallback) {
        try {
            String value = jdbc.query("SELECT setting_value FROM system_settings WHERE setting_key = ?",
                    rs -> rs.next() ? rs.getString(1) : null, key);
            int parsed = value == null ? fallback : Integer.parseInt(value.trim());
            return parsed > 0 ? parsed : fallback;
        } catch (NumberFormatException | DataAccessException e) {
            return fallback;
        }
    }
}
