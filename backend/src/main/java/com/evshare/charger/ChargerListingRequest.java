package com.evshare.charger;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

/**
 * Create or replace a charger listing (PUT semantics: omitted optional fields are cleared).
 * Only {@code name} is needed to save a draft; everything marked "required to submit" must be
 * present before the listing can be submitted and while it is approved. The address fields are
 * all-or-nothing: once any of them is sent, line 1, city, state, PIN code, latitude and
 * longitude are all required. Exact address, coordinates and access instructions are private
 * (BR-PRIV-01); the public location is derived from them (BR-PRIV-02).
 */
public record ChargerListingRequest(
        @NotBlank @Size(min = 5, max = 100) @Schema(example = "Indiranagar driveway Type 2 (7.4 kW)") String name,
        @Size(max = 2000) @Schema(description = "Required to submit") String description,
        @Schema(description = "Required to submit") PropertyType propertyType,

        @Size(max = 200) @Schema(example = "12, 4th Cross, 12th Main") String addressLine1,
        @Size(max = 200) String addressLine2,
        @Size(max = 120) String landmark,
        @Size(max = 120) @Schema(description = "Neighbourhood, shown publicly", example = "Indiranagar") String locality,
        @Size(max = 100) @Schema(example = "Bengaluru") String city,
        @Size(max = 100) @Schema(example = "Karnataka") String state,
        @Pattern(regexp = "^[1-9][0-9]{5}$", message = "must be a 6-digit Indian PIN code") String pinCode,
        @Pattern(regexp = "^(?i)IN$", message = "only India (IN) is supported")
        @Schema(example = "IN", description = "Defaults to IN") String country,
        @DecimalMin("-90") @DecimalMax("90") @Digits(integer = 2, fraction = 6) BigDecimal latitude,
        @DecimalMin("-180") @DecimalMax("180") @Digits(integer = 3, fraction = 6) BigDecimal longitude,

        @Schema(description = "Required to submit") ChargerType chargerType,
        @Size(max = 8) @Schema(description = "Required to submit; codes from GET /api/v1/public/connector-types",
                example = "[\"TYPE_2\"]") List<@NotBlank String> connectorTypes,
        @DecimalMin("0.1") @DecimalMax("350.0") @Digits(integer = 3, fraction = 1)
        @Schema(description = "Required to submit; AC up to 43 kW, DC 5-350 kW", example = "7.4") BigDecimal powerKw,
        @Size(max = 80) String manufacturer,
        @Size(max = 80) String model,
        @Min(1) @Max(20) @Schema(description = "Defaults to 1; at least one per connector type")
        Integer numberOfConnectors,
        @Schema(description = "Cable attached to the charger; defaults to false") Boolean tetheredCable,

        @Schema(description = "Required to submit") ParkingType parkingType,
        @Size(max = 500) @Schema(description = "Public parking notes") String parkingDetails,
        @Size(max = 1000) @Schema(description = "Private; shared with drivers after booking confirmation")
        String accessInstructions,
        @Size(max = 1000) String houseRules,

        @Size(max = 20) @Schema(description = "Codes from GET /api/v1/public/amenities")
        List<@NotBlank String> amenities,
        @Valid @Schema(description = "Required to submit") Pricing pricing) {

    /**
     * Time-based price in the platform currency (INR): per hour, with an optional minimum charge
     * per booking. Per-kWh pricing needs verified meter readings and is not offered (MVP).
     */
    public record Pricing(
            @NotNull @DecimalMin("1.00") @DecimalMax("100000.00") @Digits(integer = 6, fraction = 2)
            @Schema(example = "80.00") BigDecimal hourlyRate,
            @DecimalMin("0.00") @DecimalMax("100000.00") @Digits(integer = 6, fraction = 2) BigDecimal minimumPrice) {
    }
}
