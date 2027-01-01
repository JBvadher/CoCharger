package com.evshare.charger;

import io.swagger.v3.oas.annotations.Parameter;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;

/** Query parameters of the charger search. All are optional and combined with AND. */
public record ChargerSearchRequest(
        @Parameter(description = "City, exact name, ignoring case")
        @Size(max = 100) String city,

        @Parameter(description = "Part of the area / neighbourhood name, ignoring case")
        @Size(max = 120) String area,

        @Parameter(description = "6-digit PIN code")
        @Pattern(regexp = "^([1-9][0-9]{5})?$", message = "must be a 6-digit Indian PIN code") String pinCode,

        @Parameter(description = "Search centre; send together with longitude")
        @DecimalMin("-90") @DecimalMax("90") @Digits(integer = 2, fraction = 20) BigDecimal latitude,

        @Parameter(description = "Search centre; send together with latitude")
        @DecimalMin("-180") @DecimalMax("180") @Digits(integer = 3, fraction = 20) BigDecimal longitude,

        @Parameter(description = "Kilometres around the search centre (default 10, 1 to 50)")
        @DecimalMin("1") @Digits(integer = 4, fraction = 2) BigDecimal radiusKm,

        @Parameter(description = "Connector code; repeat to accept any of several")
        @Size(max = 20) List<String> connectorType,

        @Parameter(description = "AC or DC") ChargerType chargerType,

        @DecimalMin("0") @Digits(integer = 4, fraction = 1) BigDecimal minPowerKw,

        @DecimalMin("0") @Digits(integer = 4, fraction = 1) BigDecimal maxPowerKw,

        @Parameter(description = "Lowest hourly rate (INR)")
        @DecimalMin("0") @Digits(integer = 10, fraction = 2) BigDecimal minPrice,

        @Parameter(description = "Highest hourly rate (INR)")
        @DecimalMin("0") @Digits(integer = 10, fraction = 2) BigDecimal maxPrice,

        @Parameter(description = "Date in the charger's time zone with at least one bookable start")
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate availableDate,

        @Parameter(description = "HH:mm on the hour or half hour; the booking starts then. Needs availableDate",
                example = "10:00")
        @DateTimeFormat(iso = DateTimeFormat.ISO.TIME) LocalTime availableTime,

        @Parameter(description = "Booking length. Needs availableDate; default is the charger's shortest booking")
        @Min(30) @Max(1440) Integer durationMinutes,

        @Parameter(description = "Lowest average rating; unrated chargers are left out")
        @DecimalMin("1") @DecimalMax("5") @Digits(integer = 1, fraction = 2) BigDecimal minRating,

        @Parameter(description = "Amenity code; repeat to require all of several")
        @Size(max = 20) List<String> amenity,

        @Parameter(description = "distance, price, rating, power or newest, optionally with ,asc or ,desc. "
                + "Default: distance with coordinates, otherwise newest", example = "price,asc")
        @Size(max = 30) String sort,

        @Min(0) @Max(100_000) Integer page,

        @Min(1) @Max(200) Integer size) {
}
