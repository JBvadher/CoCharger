package com.evshare.charger;

/**
 * Booking limits of one listing, after applying the platform limits (BR-AVL-03, BR-BOOK-02).
 *
 * @param minDurationMinutes shortest booking
 * @param maxDurationMinutes longest booking
 * @param advanceBookingDays latest start, in days from now (advance booking window)
 * @param minNoticeMinutes   earliest start, in minutes from now (minimum booking notice)
 */
public record BookingRules(int minDurationMinutes, int maxDurationMinutes, int advanceBookingDays,
                           int minNoticeMinutes) {
}
