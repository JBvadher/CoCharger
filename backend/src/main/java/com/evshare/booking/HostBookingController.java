package com.evshare.booking;

import com.evshare.common.api.PageResponse;
import com.evshare.host.ReasonRequest;
import com.evshare.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.Set;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Bookings of the host's own chargers. Any other booking is {@code 404 NOT_FOUND}. */
@RestController
@RequestMapping("/api/v1/host/bookings")
@Tag(name = "Host: bookings")
@SecurityRequirement(name = "bearer")
@PreAuthorize("hasRole('HOST')")
@Validated
class HostBookingController {

    private final BookingCancellations cancellations;
    private final BookingViews views;

    HostBookingController(BookingCancellations cancellations, BookingViews views) {
        this.cancellations = cancellations;
        this.views = views;
    }

    @Operation(summary = "Bookings of my chargers")
    @GetMapping
    PageResponse<BookingSummary> list(@AuthenticationPrincipal CurrentUser caller,
                                      @RequestParam(required = false) Long chargerId,
                                      @RequestParam(required = false) Set<BookingStatus> status,
                                      @RequestParam(required = false) BookingPeriod period,
                                      @RequestParam(defaultValue = "0") @Min(0) @Max(10_000) int page,
                                      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return views.forHost(caller.id(), chargerId, status, period, page, size);
    }

    @Operation(summary = "One booking; the driver's phone and number plate only around a confirmed booking")
    @GetMapping("/{reference}")
    HostBookingDetail get(@AuthenticationPrincipal CurrentUser caller, @PathVariable String reference) {
        return views.hostDetail(caller.id(), reference);
    }

    @Operation(summary = "Cancel a confirmed booking before it starts (reason required, full refund)")
    @PostMapping("/{reference}/cancel")
    HostBookingDetail cancel(@AuthenticationPrincipal CurrentUser caller, @PathVariable String reference,
                             @Valid @RequestBody ReasonRequest request) {
        cancellations.cancelByHost(caller.id(), reference, request.reason().trim());
        return views.hostDetail(caller.id(), reference);
    }
}
