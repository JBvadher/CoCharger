package com.evshare.booking;

import com.evshare.common.api.PageResponse;
import com.evshare.payment.PaymentGateway.PaymentProof;
import com.evshare.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import java.net.URI;
import java.util.Set;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The signed-in driver's own bookings. Another driver's booking is always {@code 404 NOT_FOUND}. */
@RestController
@RequestMapping("/api/v1/bookings")
@Tag(name = "Bookings")
@SecurityRequirement(name = "bearer")
@Validated
class BookingController {

    /** A client-generated UUID fits. */
    static final String KEY = "[A-Za-z0-9_-]{8,40}";

    private final BookingService bookings;
    private final BookingPayments payments;
    private final BookingCancellations cancellations;
    private final BookingViews views;

    BookingController(BookingService bookings, BookingPayments payments, BookingCancellations cancellations,
                      BookingViews views) {
        this.bookings = bookings;
        this.payments = payments;
        this.cancellations = cancellations;
        this.views = views;
    }

    @Operation(summary = "Check a time and calculate its price (nothing is reserved)")
    @PostMapping("/quote")
    QuoteResponse quote(@AuthenticationPrincipal CurrentUser caller, @Valid @RequestBody BookingRequest request) {
        return views.quote(bookings.quote(caller, request));
    }

    @Operation(summary = "Reserve a time as PENDING_PAYMENT and hold it while the driver pays",
            description = "409 SLOT_UNAVAILABLE if someone else has the time. Repeating the same Idempotency-Key"
                    + " returns the existing booking with 200.")
    @PostMapping
    ResponseEntity<BookingDetail> create(@AuthenticationPrincipal CurrentUser caller,
                                         @RequestHeader("Idempotency-Key") @Pattern(regexp = KEY) String idempotencyKey,
                                         @Valid @RequestBody BookingRequest request) {
        BookingService.Created created = bookings.create(caller, request, idempotencyKey);
        BookingDetail body = views.driverDetail(created.bookingId());
        return created.isNew()
                ? ResponseEntity.created(URI.create("/api/v1/bookings/" + body.booking().reference())).body(body)
                : ResponseEntity.ok(body);
    }

    @Operation(summary = "My booking history (upcoming: next first; otherwise latest first)")
    @GetMapping
    PageResponse<BookingSummary> list(@AuthenticationPrincipal CurrentUser caller,
                                      @RequestParam(required = false) Set<BookingStatus> status,
                                      @RequestParam(required = false) BookingPeriod period,
                                      @RequestParam(defaultValue = "0") @Min(0) @Max(10_000) int page,
                                      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return views.forDriver(caller.id(), status, period, page, size);
    }

    @Operation(summary = "One booking with price, status history and, once confirmed, the exact address")
    @GetMapping("/{reference}")
    BookingDetail get(@AuthenticationPrincipal CurrentUser caller, @PathVariable String reference) {
        return views.driverDetail(caller.id(), reference);
    }

    @Operation(summary = "Start paying a held booking (or get the order already started)")
    @PostMapping("/{reference}/payment")
    PaymentSession startPayment(@AuthenticationPrincipal CurrentUser caller, @PathVariable String reference,
                                @RequestHeader("Idempotency-Key") @Pattern(regexp = KEY) String idempotencyKey) {
        return payments.start(caller.id(), reference, idempotencyKey);
    }

    @Operation(summary = "Verify the checkout's signed result; a valid payment confirms the booking",
            description = "If the hold ended and the time was taken meanwhile, the payment is refunded in full.")
    @PostMapping("/{reference}/payment/verify")
    BookingDetail verifyPayment(@AuthenticationPrincipal CurrentUser caller, @PathVariable String reference,
                                @Valid @RequestBody VerifyPaymentRequest request) {
        payments.verify(caller.id(), reference,
                new PaymentProof(request.orderId(), request.paymentId(), request.signature()));
        return views.driverDetail(caller.id(), reference);
    }

    @Operation(summary = "What cancelling now would refund")
    @GetMapping("/{reference}/cancellation-preview")
    CancellationPreview cancellationPreview(@AuthenticationPrincipal CurrentUser caller,
                                            @PathVariable String reference) {
        return cancellations.preview(caller.id(), reference);
    }

    @Operation(summary = "Cancel my booking before it starts; the refund follows its cancellation policy")
    @PostMapping("/{reference}/cancel")
    BookingDetail cancel(@AuthenticationPrincipal CurrentUser caller, @PathVariable String reference,
                         @Valid @RequestBody(required = false) CancelRequest request) {
        String reason = request == null || request.reason() == null || request.reason().isBlank() ? null
                : request.reason().trim();
        return views.driverDetail(cancellations.cancelByDriver(caller.id(), reference, reason));
    }
}
