package com.evshare.common.error;

import org.springframework.http.HttpStatus;

/**
 * Stable machine-readable error codes (docs/api-conventions.md §5).
 * Each code carries its HTTP status and default message so they cannot drift.
 * Business modules add their codes here when implemented.
 */
public enum ErrorCode {
    VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "Some fields are invalid."),
    MALFORMED_REQUEST(HttpStatus.BAD_REQUEST, "The request could not be read."),
    INVALID_OR_EXPIRED_TOKEN(HttpStatus.BAD_REQUEST, "This link is invalid or has expired. Request a new one."),
    UNAUTHENTICATED(HttpStatus.UNAUTHORIZED, "Authentication is required."),
    TOKEN_EXPIRED(HttpStatus.UNAUTHORIZED, "Your access token has expired."),
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "The email or password is incorrect."),
    FORBIDDEN(HttpStatus.FORBIDDEN, "You do not have permission to perform this action."),
    EMAIL_NOT_VERIFIED(HttpStatus.FORBIDDEN, "Please verify your email address first."),
    ACCOUNT_SUSPENDED(HttpStatus.FORBIDDEN, "This account has been deactivated. Please contact support."),
    ORIGIN_NOT_ALLOWED(HttpStatus.FORBIDDEN, "This request did not come from an allowed origin."),
    NOT_FOUND(HttpStatus.NOT_FOUND, "The requested resource was not found."),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "This HTTP method is not supported for this resource."),
    CONCURRENT_MODIFICATION(HttpStatus.CONFLICT,
            "This item was changed by someone else. Reload it and try again."),
    EMAIL_ALREADY_REGISTERED(HttpStatus.CONFLICT, "An account with this email already exists."),
    ACCOUNT_STATE_CONFLICT(HttpStatus.CONFLICT, "The account is not in a state that allows this action."),
    UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "This content type is not supported."),
    HOST_CAPABILITY_SUSPENDED(HttpStatus.CONFLICT,
            "Your host capability has been suspended. Please contact support."),
    HOST_ONBOARDING_LOCKED(HttpStatus.CONFLICT,
            "These host details cannot be changed in the current onboarding state."),
    HOST_STATUS_CONFLICT(HttpStatus.CONFLICT, "The host application is not in a state that allows this action."),
    HOST_ONBOARDING_INCOMPLETE(HttpStatus.UNPROCESSABLE_CONTENT,
            "Complete all onboarding steps before submitting."),
    HOST_NOT_VERIFIED(HttpStatus.FORBIDDEN, "Complete host verification before listing chargers."),
    CHARGER_LISTING_LOCKED(HttpStatus.CONFLICT, "This listing cannot be changed in its current status."),
    CHARGER_STATUS_CONFLICT(HttpStatus.CONFLICT, "The listing is not in a state that allows this action."),
    CHARGER_LISTING_INCOMPLETE(HttpStatus.UNPROCESSABLE_CONTENT,
            "Complete all required listing details before submitting."),
    CHARGER_LIMIT_REACHED(HttpStatus.UNPROCESSABLE_CONTENT, "You have reached the maximum number of listings."),
    CHARGER_PHOTO_LIMIT_REACHED(HttpStatus.UNPROCESSABLE_CONTENT,
            "This listing already has the maximum number of photos."),
    CHARGER_PHOTO_REQUIRED(HttpStatus.UNPROCESSABLE_CONTENT, "A submitted listing must keep at least one photo."),
    CHARGER_HAS_ACTIVE_BOOKINGS(HttpStatus.CONFLICT,
            "This listing has upcoming or ongoing bookings and cannot be archived yet."),
    AVAILABILITY_ALREADY_SET(HttpStatus.CONFLICT,
            "Availability is already set for this listing. Use PUT to replace it."),
    BLOCK_OVERLAPS_BOOKING(HttpStatus.CONFLICT,
            "Bookings already use part of this time. Cancel them first or choose another time."),
    AVAILABILITY_BLOCK_LIMIT_REACHED(HttpStatus.UNPROCESSABLE_CONTENT,
            "This listing has reached the maximum number of blocked periods."),
    CHARGER_NOT_AVAILABLE(HttpStatus.NOT_FOUND, "This charger is not available for booking."),
    OWN_CHARGER(HttpStatus.UNPROCESSABLE_CONTENT, "You cannot book your own charger."),
    VEHICLE_NOT_FOUND(HttpStatus.UNPROCESSABLE_CONTENT, "Choose one of your vehicles."),
    VEHICLE_INCOMPATIBLE(HttpStatus.UNPROCESSABLE_CONTENT, "This vehicle cannot use this charger's connectors."),
    INVALID_TIME_STEP(HttpStatus.UNPROCESSABLE_CONTENT, "Start and end must be on the hour or half hour."),
    INVALID_DURATION(HttpStatus.UNPROCESSABLE_CONTENT, "This booking length is not allowed."),
    LEAD_TIME_TOO_SHORT(HttpStatus.UNPROCESSABLE_CONTENT, "This start time is too soon."),
    BEYOND_BOOKING_HORIZON(HttpStatus.UNPROCESSABLE_CONTENT, "This start time is too far ahead."),
    OUTSIDE_AVAILABILITY(HttpStatus.UNPROCESSABLE_CONTENT, "The charger is not open at this time."),
    TEMPORARILY_CLOSED(HttpStatus.UNPROCESSABLE_CONTENT, "The charger is temporarily closed."),
    SLOT_BLOCKED(HttpStatus.UNPROCESSABLE_CONTENT, "The host has blocked this time."),
    SLOT_UNAVAILABLE(HttpStatus.CONFLICT, "This time is already booked."),
    TOO_MANY_PENDING(HttpStatus.UNPROCESSABLE_CONTENT, "Pay for or cancel your unpaid bookings first."),
    TOO_MANY_OVERLAPPING(HttpStatus.UNPROCESSABLE_CONTENT, "You already have bookings at this time."),
    IDEMPOTENCY_KEY_REUSED(HttpStatus.UNPROCESSABLE_CONTENT,
            "This Idempotency-Key was already used for a different request."),
    INVALID_BOOKING_STATE(HttpStatus.CONFLICT, "The booking is not in a state that allows this action."),
    BOOKING_HOLD_EXPIRED(HttpStatus.CONFLICT, "The time to pay has run out. Please book again."),
    CANCELLATION_NOT_ALLOWED(HttpStatus.CONFLICT, "A booking can only be cancelled before it starts."),
    PAYMENT_VERIFICATION_FAILED(HttpStatus.BAD_REQUEST, "The payment could not be verified."),
    PAYMENT_AMOUNT_MISMATCH(HttpStatus.CONFLICT,
            "The paid amount does not match the booking. Our team will review this payment."),
    WEBHOOK_REJECTED(HttpStatus.BAD_REQUEST, "The event was not accepted."),
    REFUND_NOT_POSSIBLE(HttpStatus.CONFLICT, "This refund is not possible."),
    PAYOUT_MISMATCH(HttpStatus.CONFLICT,
            "The earnings or their total are not what can be paid out. Reload them and check the transfer."),
    PAYOUT_REFERENCE_USED(HttpStatus.CONFLICT, "Another payout to this host already has this reference."),
    PAYMENTS_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "Payments are not available at the moment."),
    PROVIDER_ERROR(HttpStatus.BAD_GATEWAY, "The payment provider did not respond correctly. Please try again."),
    PAYLOAD_TOO_LARGE(HttpStatus.CONTENT_TOO_LARGE, "The uploaded file is too large."),
    PHONE_REQUIRED(HttpStatus.UNPROCESSABLE_CONTENT, "Add your mobile number to your profile first."),
    ADDRESS_LIMIT_REACHED(HttpStatus.UNPROCESSABLE_CONTENT, "You have reached the maximum number of addresses."),
    VEHICLE_LIMIT_REACHED(HttpStatus.UNPROCESSABLE_CONTENT, "You have reached the maximum number of vehicles."),
    VEHICLE_ALREADY_REGISTERED(HttpStatus.CONFLICT, "You already have a vehicle with this registration number."),
    VEHICLE_IN_USE(HttpStatus.CONFLICT,
            "This vehicle is used by an upcoming or ongoing booking and cannot be deleted yet."),
    SELF_ACTION_NOT_ALLOWED(HttpStatus.UNPROCESSABLE_CONTENT, "You cannot perform this action on your own account."),
    LOGIN_LOCKED(HttpStatus.LOCKED, "Too many failed attempts. Login is temporarily locked."),
    RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS, "Too many requests. Please wait and try again."),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred. Please try again later."),
    TRY_AGAIN(HttpStatus.SERVICE_UNAVAILABLE, "The service is busy. Please try again in a moment.");

    private final HttpStatus status;
    private final String defaultMessage;

    ErrorCode(HttpStatus status, String defaultMessage) {
        this.status = status;
        this.defaultMessage = defaultMessage;
    }

    public HttpStatus status() {
        return status;
    }

    public String defaultMessage() {
        return defaultMessage;
    }
}
