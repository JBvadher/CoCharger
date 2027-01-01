package com.evshare.booking;

import com.evshare.common.api.PageResponse;
import com.evshare.payment.PaymentStatus;
import com.evshare.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The signed-in driver's own payments. */
@RestController
@RequestMapping("/api/v1/payments")
@Tag(name = "Payments")
@SecurityRequirement(name = "bearer")
@Validated
class PaymentHistoryController {

    private final PaymentHistory history;

    PaymentHistoryController(PaymentHistory history) {
        this.history = history;
    }

    @Operation(summary = "My payments with their refunds, latest first")
    @GetMapping
    PageResponse<PaymentView> list(@AuthenticationPrincipal CurrentUser caller,
                                   @RequestParam(required = false) PaymentStatus status,
                                   @RequestParam(defaultValue = "0") @Min(0) @Max(10_000) int page,
                                   @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return history.list(caller.id(), status, null, page, size);
    }
}
