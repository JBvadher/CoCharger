package com.evshare.vehicle;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

/**
 * Create or fully replace a vehicle. Optional fields left out are cleared on update.
 * Connector types are codes from {@code GET /api/v1/public/connector-types}; DC charging power
 * needs a DC-capable connector. The registration number is optional and private to the owner
 * (BR-PRIV-04); spaces and hyphens are removed and letters upper-cased.
 */
public record VehicleRequest(
        @NotBlank @Size(max = 60) @Schema(example = "Tata") String manufacturer,
        @NotBlank @Size(max = 60) @Schema(example = "Nexon EV") String model,
        @Size(max = 60) @Schema(example = "Empowered+ LR") String variant,
        @Size(max = 60) @Schema(example = "Daily car") String nickname,
        @Min(1990) @Max(2100) @Schema(example = "2024") Integer modelYear,
        @Size(max = 20) @Schema(example = "KA01AB1234") String registrationNumber,
        @NotEmpty @Size(max = 8) @Schema(example = "[\"CCS2\"]") List<String> connectorTypes,
        @NotNull @DecimalMin("1.00") @DecimalMax("300.00") @Digits(integer = 3, fraction = 2)
        @Schema(example = "40.50") BigDecimal batteryCapacityKwh,
        @NotNull @DecimalMin("1.00") @DecimalMax("50.00") @Digits(integer = 2, fraction = 2)
        @Schema(example = "7.20", description = "Maximum AC charging power in kW") BigDecimal acChargingKw,
        @DecimalMin("1.00") @DecimalMax("500.00") @Digits(integer = 3, fraction = 2)
        @Schema(example = "60.00", description = "Maximum DC charging power in kW; omit for AC-only vehicles")
        BigDecimal dcChargingKw,
        @Size(max = 255) @Schema(example = "vehicles/42/3f2a1c9e-8d4b-4e7a-9c1d-2b5e6f7a8b9c.jpg") String imageKey) {
}
