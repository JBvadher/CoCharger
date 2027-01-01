package com.evshare.earnings;

import com.evshare.common.api.PageResponse;
import com.evshare.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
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

/** Manual payouts: see what is due, transfer it outside EVShare, then record the transfer. */
@RestController
@RequestMapping("/api/v1/admin/payouts")
@Tag(name = "Admin: payouts")
@SecurityRequirement(name = "bearer")
@PreAuthorize("hasRole('ADMIN')")
@Validated
class AdminPayoutController {

    private final EarningsQueries queries;
    private final HostPayouts payouts;

    AdminPayoutController(EarningsQueries queries, HostPayouts payouts) {
        this.queries = queries;
        this.payouts = payouts;
    }

    @Operation(summary = "Hosts with earnings ready to be paid out")
    @GetMapping("/due")
    PageResponse<DuePayout> due(@RequestParam(defaultValue = "0") @Min(0) @Max(10_000) int page,
                                @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return queries.due(page, size);
    }

    @Operation(summary = "What one host can be paid now, with the earnings to settle")
    @GetMapping("/due/{hostProfileId}")
    DuePayout dueTo(@PathVariable long hostProfileId) {
        return queries.due(hostProfileId);
    }

    @Operation(summary = "Recorded payouts, latest first")
    @GetMapping
    PageResponse<PayoutResponse> list(@RequestParam(required = false) Long hostProfileId,
                                      @RequestParam(defaultValue = "0") @Min(0) @Max(10_000) int page,
                                      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return queries.payouts(hostProfileId, page, size);
    }

    @Operation(summary = "One payout with the earnings it paid")
    @GetMapping("/{payoutId}")
    PayoutResponse get(@PathVariable long payoutId) {
        return queries.payout(null, payoutId);
    }

    @Operation(summary = "Record a transfer that was made (repeating the same request changes nothing)",
            description = "409 PAYOUT_MISMATCH unless all earnings are AVAILABLE and add up to the amount.")
    @PostMapping
    PayoutResponse record(@AuthenticationPrincipal CurrentUser admin, @Valid @RequestBody RecordPayoutRequest request,
                          HttpServletRequest http) {
        return queries.payout(null, payouts.record(admin.id(), request, http.getRemoteAddr()));
    }
}
