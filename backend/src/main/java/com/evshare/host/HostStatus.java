package com.evshare.host;

/**
 * Onboarding and verification state of a host ({@code host_profiles.status}).
 * <pre>
 * DRAFT → SUBMITTED → UNDER_REVIEW → VERIFIED | REJECTED
 * REJECTED → (host edits) → SUBMITTED
 * VERIFIED → SUSPENDED → VERIFIED   (admin)
 * </pre>
 * Only VERIFIED hosts may publish chargers (BR-CHG-04, checked by the charger module).
 */
public enum HostStatus {
    DRAFT,
    SUBMITTED,
    UNDER_REVIEW,
    VERIFIED,
    REJECTED,
    SUSPENDED;

    /** The host may change onboarding details (profile type, business, documents, payout). */
    boolean editable() {
        return this == DRAFT || this == REJECTED;
    }
}
