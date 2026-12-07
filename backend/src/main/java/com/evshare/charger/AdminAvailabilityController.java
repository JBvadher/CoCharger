package com.evshare.charger;

import com.evshare.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Admin view and correction of any listing's availability (replacements are audited). */
@RestController
@RequestMapping("/api/v1/admin/chargers/{chargerId}/availability")
@Tag(name = "Admin: charger availability")
@SecurityRequirement(name = "bearer")
@PreAuthorize("hasRole('ADMIN')")
@Validated
class AdminAvailabilityController {

    private final AvailabilityService availability;

    AdminAvailabilityController(AvailabilityService availability) {
        this.availability = availability;
    }

    @Operation(summary = "A listing's availability")
    @GetMapping
    AvailabilityResponse get(@PathVariable long chargerId) {
        return availability.getForAdmin(chargerId);
    }

    @Operation(summary = "Replace a listing's availability rules or time zone (audited)")
    @PutMapping
    AvailabilityResponse replace(@AuthenticationPrincipal CurrentUser admin, @PathVariable long chargerId,
                                 @Valid @RequestBody AvailabilityRequest request, HttpServletRequest http) {
        return availability.replaceByAdmin(admin, chargerId, request, http.getRemoteAddr());
    }

    @Operation(summary = "Open hours per local date, up to 31 days")
    @GetMapping("/calendar")
    AvailabilityCalendarResponse calendar(@PathVariable long chargerId,
                                          @RequestParam(required = false)
                                          @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                          @RequestParam(defaultValue = "7") int days) {
        return availability.calendarForAdmin(chargerId, from, days);
    }

    @Operation(summary = "Check a requested interval against the listing's rules")
    @PostMapping("/validate")
    IntervalCheckResponse validate(@PathVariable long chargerId, @Valid @RequestBody IntervalCheckRequest request) {
        return availability.checkForAdmin(chargerId, request);
    }
}
