package com.evshare.address;

import com.evshare.common.error.ApiException;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.Locale;

/**
 * Create or replace a HOME or BILLING address. Coordinates are optional but must be sent
 * together. Indian addresses (country {@code IN}, the default) need a 6-digit PIN code.
 */
public record AddressRequest(
        @NotNull @Schema(allowableValues = {"HOME", "BILLING"}) AddressType type,
        @Size(max = 60) @Schema(example = "Home") String label,
        @NotBlank @Size(max = 200) String line1,
        @Size(max = 200) String line2,
        @Size(max = 120) String landmark,
        @Size(max = 120) String locality,
        @NotBlank @Size(max = 100) String city,
        @Size(max = 100) String stateRegion,
        @NotBlank @Size(max = 20) @Pattern(regexp = "^[A-Za-z0-9][A-Za-z0-9 -]{1,18}[A-Za-z0-9]$",
                message = "must be 3-20 letters, digits, spaces or hyphens") String postalCode,
        @Pattern(regexp = "^[A-Za-z]{2}$", message = "must be an ISO 3166-1 alpha-2 code")
        @Schema(example = "IN", description = "Defaults to IN") String countryCode,
        @DecimalMin("-90") @DecimalMax("90") @Digits(integer = 2, fraction = 6) BigDecimal latitude,
        @DecimalMin("-180") @DecimalMax("180") @Digits(integer = 3, fraction = 6) BigDecimal longitude) {

    private static final java.util.regex.Pattern INDIAN_PIN = java.util.regex.Pattern.compile("^[1-9][0-9]{5}$");

    @AssertTrue(message = "latitude and longitude must be given together")
    @Schema(hidden = true)
    public boolean isCoordinatesPaired() {
        return (latitude == null) == (longitude == null);
    }

    /** Trimmed values with blanks as null; service-level rules that need several fields. */
    Normalized normalize() {
        if (type == AddressType.CHARGER_SITE) {
            throw ApiException.invalidField("type", "NOT_ALLOWED",
                    "Charger site addresses are managed with the charger listing.");
        }
        String country = countryCode == null || countryCode.isBlank() ? "IN" : countryCode.trim().toUpperCase(Locale.ROOT);
        String postal = postalCode.trim().toUpperCase(Locale.ROOT);
        if ("IN".equals(country) && !INDIAN_PIN.matcher(postal).matches()) {
            throw ApiException.invalidField("postalCode", "INVALID_PIN_CODE", "Indian PIN codes have 6 digits.");
        }
        return new Normalized(type, clean(label), line1.trim(), clean(line2), clean(landmark), clean(locality),
                city.trim(), clean(stateRegion), postal, country, latitude, longitude);
    }

    private static String clean(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    record Normalized(AddressType type, String label, String line1, String line2, String landmark, String locality,
                      String city, String stateRegion, String postalCode, String countryCode, BigDecimal latitude,
                      BigDecimal longitude) {
    }
}
