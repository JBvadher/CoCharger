package com.evshare.charger;

import com.evshare.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Availability of the host's own listings. Another host's listing is always {@code 404 NOT_FOUND}. */
@RestController
@RequestMapping("/api/v1/host/chargers/{chargerId}/availability")
@Tag(name = "Host: charger availability")
@SecurityRequirement(name = "bearer")
@PreAuthorize("hasRole('HOST')")
@Validated
class HostAvailabilityController {

    private final AvailabilityService availability;

    HostAvailabilityController(AvailabilityService availability) {
        this.availability = availability;
    }

    @Operation(summary = "Time zone, weekly windows, booking rules, closure and upcoming blocks")
    @GetMapping
    AvailabilityResponse get(@AuthenticationPrincipal CurrentUser caller, @PathVariable long chargerId) {
        return availability.get(caller, chargerId);
    }

    @Operation(summary = "Create availability rules (409 AVAILABILITY_ALREADY_SET if windows exist)")
    @PostMapping
    ResponseEntity<AvailabilityResponse> create(@AuthenticationPrincipal CurrentUser caller,
                                                @PathVariable long chargerId,
                                                @Valid @RequestBody AvailabilityRequest request) {
        return ResponseEntity.created(URI.create("/api/v1/host/chargers/" + chargerId + "/availability"))
                .body(availability.create(caller, chargerId, request));
    }

    @Operation(summary = "Replace availability rules (weekly schedule, custom windows, booking rules, time zone)")
    @PutMapping
    AvailabilityResponse replace(@AuthenticationPrincipal CurrentUser caller, @PathVariable long chargerId,
                                 @Valid @RequestBody AvailabilityRequest request) {
        return availability.replace(caller, chargerId, request);
    }

    @Operation(summary = "Open hours per local date (windows minus blocks and closure), up to 31 days")
    @GetMapping("/calendar")
    AvailabilityCalendarResponse calendar(
            @AuthenticationPrincipal CurrentUser caller, @PathVariable long chargerId,
            @Parameter(description = "First local date (default: today in the listing's time zone)")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(defaultValue = "7") int days) {
        return availability.calendar(caller, chargerId, from, days);
    }

    @Operation(summary = "Check whether a requested interval satisfies the listing's availability rules")
    @PostMapping("/validate")
    IntervalCheckResponse validate(@AuthenticationPrincipal CurrentUser caller, @PathVariable long chargerId,
                                   @Valid @RequestBody IntervalCheckRequest request) {
        return availability.check(caller, chargerId, request);
    }

    @Operation(summary = "Block dates or a time range (BLOCKED or HOLIDAY); 409 if bookings use the time")
    @PostMapping("/blocks")
    ResponseEntity<AvailabilityResponse.Block> addBlock(@AuthenticationPrincipal CurrentUser caller,
                                                        @PathVariable long chargerId,
                                                        @Valid @RequestBody BlockRequest request) {
        AvailabilityResponse.Block block = availability.addBlock(caller, chargerId, request);
        return ResponseEntity.created(URI.create("/api/v1/host/chargers/" + chargerId + "/availability/blocks/"
                + block.id())).body(block);
    }

    @Operation(summary = "Remove a blocked period")
    @DeleteMapping("/blocks/{blockId}")
    ResponseEntity<Void> removeBlock(@AuthenticationPrincipal CurrentUser caller, @PathVariable long chargerId,
                                     @PathVariable long blockId) {
        availability.removeBlock(caller, chargerId, blockId);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Close temporarily (from now or a given time, until a time or until reopened)")
    @PutMapping("/closure")
    AvailabilityResponse close(@AuthenticationPrincipal CurrentUser caller, @PathVariable long chargerId,
                               @Valid @RequestBody ClosureRequest request) {
        return availability.close(caller, chargerId, request);
    }

    @Operation(summary = "End the temporary closure")
    @DeleteMapping("/closure")
    AvailabilityResponse reopen(@AuthenticationPrincipal CurrentUser caller, @PathVariable long chargerId) {
        return availability.reopen(caller, chargerId);
    }
}
