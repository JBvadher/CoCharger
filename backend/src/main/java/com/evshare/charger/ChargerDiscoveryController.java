package com.evshare.charger;

import com.evshare.common.api.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.LocalDate;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public charger discovery, no sign-in needed (FR-SRCH-01). Only discoverable listings
 * (BR-CHG-07) and only approximate locations (BR-PRIV-02) are ever returned; any other listing
 * is {@code 404 NOT_FOUND}, also for its own host and for admins, who have their own APIs.
 */
@RestController
@RequestMapping("/api/v1/chargers")
@Tag(name = "Charger discovery")
class ChargerDiscoveryController {

    private final ChargerDiscoveryService discovery;
    private final AvailabilityService availability;

    ChargerDiscoveryController(ChargerDiscoveryService discovery, AvailabilityService availability) {
        this.discovery = discovery;
        this.availability = availability;
    }

    @Operation(summary = "Browse or search published chargers",
            description = "/chargers and /chargers/search take the same filters, sorting and paging.")
    @GetMapping({"", "/search"})
    PageResponse<PublicChargerSummary> search(@Valid @ParameterObject ChargerSearchRequest request) {
        return discovery.search(request);
    }

    @Operation(summary = "Published chargers around a point, nearest first",
            description = "latitude and longitude are required; every search filter also works here.")
    @GetMapping("/nearby")
    PageResponse<PublicChargerSummary> nearby(@Valid @ParameterObject ChargerSearchRequest request) {
        return discovery.nearby(request);
    }

    @Operation(summary = "Public details of a charger (approximate location only)")
    @GetMapping("/{id}")
    PublicChargerDetail detail(@PathVariable long id) {
        return discovery.detail(id);
    }

    @Operation(summary = "Photo of a published charger (image/jpeg)")
    @GetMapping("/{id}/photos/{photoId}")
    ResponseEntity<byte[]> photo(@PathVariable long id, @PathVariable long photoId) {
        return ChargerPhotoResponses.publicPhoto(discovery.photo(id, photoId));
    }

    @Operation(summary = "Bookable start times per day (nothing is reserved)")
    @GetMapping("/{id}/availability")
    PublicAvailabilityResponse availability(
            @PathVariable long id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(defaultValue = "7") @Min(1) @Max(AvailabilityService.MAX_CALENDAR_DAYS) int days) {
        return availability.publicSlots(id, from, days);
    }
}
