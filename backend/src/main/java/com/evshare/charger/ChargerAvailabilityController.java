package com.evshare.charger;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Interval check for any signed-in user (drivers before booking). Only discoverable listings
 * (PUBLISHED, VERIFIED host, ACTIVE account); anything else is {@code 404 NOT_FOUND}.
 */
@RestController
@RequestMapping("/api/v1/chargers/{chargerId}/availability")
@Tag(name = "Charger availability")
@SecurityRequirement(name = "bearer")
class ChargerAvailabilityController {

    private final AvailabilityService availability;

    ChargerAvailabilityController(AvailabilityService availability) {
        this.availability = availability;
    }

    @Operation(summary = "Check whether a requested interval can be booked (nothing is reserved)")
    @PostMapping("/validate")
    IntervalCheckResponse validate(@PathVariable long chargerId, @Valid @RequestBody IntervalCheckRequest request) {
        return availability.checkPublic(chargerId, request);
    }
}
