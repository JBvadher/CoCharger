package com.evshare.auth;

import java.time.Duration;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Login lockout values from {@code system_settings} (BR-ACC-06), editable by admins without a
 * restart. Falls back to the documented defaults (5 attempts, 15 minutes) if a row is missing.
 */
@Component
class AuthSettings {

    static final String MAX_FAILED_LOGINS = "auth.max_failed_logins";
    static final String LOCKOUT_MINUTES = "auth.lockout_minutes";

    private final JdbcTemplate jdbc;

    AuthSettings(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    int maxFailedLogins() {
        return positiveInt(MAX_FAILED_LOGINS, 5);
    }

    Duration lockoutDuration() {
        return Duration.ofMinutes(positiveInt(LOCKOUT_MINUTES, 15));
    }

    private int positiveInt(String key, int fallback) {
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
