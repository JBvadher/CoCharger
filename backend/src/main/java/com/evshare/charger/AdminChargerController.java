package com.evshare.charger;

import com.evshare.common.api.PageResponse;
import com.evshare.host.ReasonRequest;
import com.evshare.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.Set;
import org.springframework.http.ResponseEntity;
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

/** Admin moderation of charger listings (API only; the admin UI comes in a later phase). */
@RestController
@RequestMapping("/api/v1/admin/chargers")
@Tag(name = "Admin: charger listings")
@SecurityRequirement(name = "bearer")
@PreAuthorize("hasRole('ADMIN')")
@Validated
class AdminChargerController {

    private final ChargerReviewService reviews;

    AdminChargerController(ChargerReviewService reviews) {
        this.reviews = reviews;
    }

    @Operation(summary = "Listings, oldest submission first (default: SUBMITTED and UNDER_REVIEW)")
    @GetMapping
    PageResponse<ChargerListingSummary> list(
            @Parameter(description = "One or more statuses") @RequestParam(required = false) Set<ChargerStatus> status,
            @RequestParam(defaultValue = "0") @Min(0) @Max(10_000) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return reviews.list(status, page, size);
    }

    @Operation(summary = "A listing with its private address, price and photos")
    @GetMapping("/{chargerId}")
    ChargerListingResponse get(@PathVariable long chargerId) {
        return reviews.get(chargerId);
    }

    @Operation(summary = "One photo of a listing (image/jpeg)")
    @GetMapping("/{chargerId}/photos/{photoId}")
    ResponseEntity<byte[]> photo(@PathVariable long chargerId, @PathVariable long photoId) {
        return ChargerPhotoResponses.of(reviews.photo(chargerId, photoId));
    }

    @Operation(summary = "Correct a listing (same rules as the host's edit; audited)")
    @PutMapping("/{chargerId}")
    ChargerListingResponse update(@AuthenticationPrincipal CurrentUser admin, @PathVariable long chargerId,
                                  @Valid @RequestBody ChargerListingRequest request, HttpServletRequest http) {
        return reviews.update(admin, chargerId, request, http.getRemoteAddr());
    }

    @Operation(summary = "Start reviewing (SUBMITTED → UNDER_REVIEW)")
    @PostMapping("/{chargerId}/start-review")
    ChargerListingResponse startReview(@AuthenticationPrincipal CurrentUser admin, @PathVariable long chargerId,
                                       HttpServletRequest http) {
        return reviews.startReview(admin, chargerId, http.getRemoteAddr());
    }

    @Operation(summary = "Approve (UNDER_REVIEW → APPROVED); the host then publishes it")
    @PostMapping("/{chargerId}/approve")
    ChargerListingResponse approve(@AuthenticationPrincipal CurrentUser admin, @PathVariable long chargerId,
                                   HttpServletRequest http) {
        return reviews.approve(admin, chargerId, http.getRemoteAddr());
    }

    @Operation(summary = "Reject with a reason shown to the host (SUBMITTED/UNDER_REVIEW → REJECTED)")
    @PostMapping("/{chargerId}/reject")
    ChargerListingResponse reject(@AuthenticationPrincipal CurrentUser admin, @PathVariable long chargerId,
                                  @Valid @RequestBody ReasonRequest request, HttpServletRequest http) {
        return reviews.reject(admin, chargerId, request.reason().trim(), http.getRemoteAddr());
    }

    @Operation(summary = "Suspend an approved listing (APPROVED/PUBLISHED/PAUSED → SUSPENDED)")
    @PostMapping("/{chargerId}/suspend")
    ChargerListingResponse suspend(@AuthenticationPrincipal CurrentUser admin, @PathVariable long chargerId,
                                   @Valid @RequestBody ReasonRequest request, HttpServletRequest http) {
        return reviews.suspend(admin, chargerId, request.reason().trim(), http.getRemoteAddr());
    }

    @Operation(summary = "Lift a suspension (SUSPENDED → APPROVED)")
    @PostMapping("/{chargerId}/reinstate")
    ChargerListingResponse reinstate(@AuthenticationPrincipal CurrentUser admin, @PathVariable long chargerId,
                                     @Valid @RequestBody ReasonRequest request, HttpServletRequest http) {
        return reviews.reinstate(admin, chargerId, request.reason().trim(), http.getRemoteAddr());
    }

    @Operation(summary = "Archive a listing (final; 409 while bookings still need it)")
    @PostMapping("/{chargerId}/archive")
    ChargerListingResponse archive(@AuthenticationPrincipal CurrentUser admin, @PathVariable long chargerId,
                                   @Valid @RequestBody ReasonRequest request, HttpServletRequest http) {
        return reviews.archive(admin, chargerId, request.reason().trim(), http.getRemoteAddr());
    }
}
