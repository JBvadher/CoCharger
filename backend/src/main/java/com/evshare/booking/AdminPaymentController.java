package com.evshare.booking;

import com.evshare.common.api.PageResponse;
import com.evshare.host.ReasonRequest;
import com.evshare.payment.PaymentStatus;
import com.evshare.payment.RefundStatus;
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

/** Payments and refunds for admins. Amounts and statuses cannot be edited (BR-ADM-03). */
@RestController
@RequestMapping("/api/v1/admin")
@Tag(name = "Admin: payments and refunds")
@SecurityRequirement(name = "bearer")
@PreAuthorize("hasRole('ADMIN')")
@Validated
class AdminPaymentController {

    private final PaymentHistory history;
    private final BookingRefunds refunds;

    AdminPaymentController(PaymentHistory history, BookingRefunds refunds) {
        this.history = history;
        this.refunds = refunds;
    }

    @Operation(summary = "All payments, latest first; refundStatus=FAILED lists refunds to retry")
    @GetMapping("/payments")
    PageResponse<PaymentView> list(@RequestParam(required = false) PaymentStatus status,
                                   @RequestParam(required = false) RefundStatus refundStatus,
                                   @RequestParam(defaultValue = "0") @Min(0) @Max(10_000) int page,
                                   @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return history.list(null, status, refundStatus, page, size);
    }

    @Operation(summary = "One payment with its refunds and ledger entries")
    @GetMapping("/payments/{paymentId}")
    PaymentView get(@PathVariable long paymentId) {
        return history.get(paymentId);
    }

    @Operation(summary = "Return a FLAGGED payment to the driver in full (reason required, audited)")
    @PostMapping("/payments/{paymentId}/refund")
    PaymentView refund(@AuthenticationPrincipal CurrentUser admin, @PathVariable long paymentId,
                       @Valid @RequestBody ReasonRequest request, HttpServletRequest http) {
        refunds.refundFlagged(admin.id(), paymentId, request.reason().trim(), http.getRemoteAddr());
        return history.get(paymentId);
    }

    @Operation(summary = "Try a FAILED refund again (reason required, audited)")
    @PostMapping("/refunds/{refundId}/retry")
    PaymentView retry(@AuthenticationPrincipal CurrentUser admin, @PathVariable long refundId,
                      @Valid @RequestBody ReasonRequest request, HttpServletRequest http) {
        return history.get(refunds.retry(admin.id(), refundId, request.reason().trim(), http.getRemoteAddr()));
    }
}
