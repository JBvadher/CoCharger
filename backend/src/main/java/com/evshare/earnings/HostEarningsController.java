package com.evshare.earnings;

import com.evshare.common.api.PageResponse;
import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import com.evshare.host.HostDirectory;
import com.evshare.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The signed-in host's own money. Nothing of another host is ever visible. */
@RestController
@RequestMapping("/api/v1/host")
@Tag(name = "Host: earnings and payouts")
@SecurityRequirement(name = "bearer")
@PreAuthorize("hasRole('HOST')")
@Validated
class HostEarningsController {

    private final EarningsQueries queries;
    private final HostDirectory hosts;

    HostEarningsController(EarningsQueries queries, HostDirectory hosts) {
        this.queries = queries;
        this.hosts = hosts;
    }

    @Operation(summary = "Balance, and what was earned in a period, in total and per charger",
            description = "Pending, available, on hold and paid out are always the current balance; from and to limit"
                    + " only the period figures (both days included, platform time zone).")
    @GetMapping("/earnings/summary")
    EarningsSummary summary(@AuthenticationPrincipal CurrentUser caller, @RequestParam(required = false) Long chargerId,
                            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
                            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to) {
        return queries.summary(hostId(caller), chargerId, from, to);
    }

    @Operation(summary = "Earnings per booking, with commission and refund adjustments, latest first")
    @GetMapping("/earnings")
    PageResponse<EarningResponse> earnings(@AuthenticationPrincipal CurrentUser caller,
                                           @RequestParam(required = false) EarningStatus status,
                                           @RequestParam(required = false) Long chargerId,
                                           @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
                                           @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to,
                                           @RequestParam(defaultValue = "0") @Min(0) @Max(10_000) int page,
                                           @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return queries.earnings(hostId(caller), status, chargerId, from, to, page, size);
    }

    @Operation(summary = "My payouts, latest first")
    @GetMapping("/payouts")
    PageResponse<PayoutResponse> payouts(@AuthenticationPrincipal CurrentUser caller,
                                         @RequestParam(defaultValue = "0") @Min(0) @Max(10_000) int page,
                                         @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return queries.payouts(hostId(caller), page, size);
    }

    @Operation(summary = "One payout with the earnings it paid")
    @GetMapping("/payouts/{payoutId}")
    PayoutResponse payout(@AuthenticationPrincipal CurrentUser caller, @PathVariable long payoutId) {
        return queries.payout(hostId(caller), payoutId);
    }

    private long hostId(CurrentUser caller) {
        return hosts.findByUserId(caller.id()).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND)).hostProfileId();
    }
}
