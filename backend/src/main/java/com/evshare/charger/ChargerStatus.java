package com.evshare.charger;

import java.util.EnumSet;
import java.util.Set;

/**
 * Listing workflow ({@code chargers.status}, V16).
 * <pre>
 * DRAFT → SUBMITTED → UNDER_REVIEW → APPROVED | REJECTED       (host submits, admin reviews)
 * REJECTED → (host edits) → SUBMITTED
 * APPROVED → PUBLISHED ⇄ PAUSED                                 (host publishes, pauses, resumes)
 * APPROVED | PUBLISHED | PAUSED → SUSPENDED → APPROVED          (admin)
 * APPROVED | PUBLISHED | PAUSED → SUBMITTED                     (material edit, BR-CHG-05)
 * any → ARCHIVED                                                (host or admin, final)
 * </pre>
 * Only PUBLISHED listings of a VERIFIED host with an ACTIVE account may ever be shown publicly
 * (BR-CHG-07).
 */
public enum ChargerStatus {
    DRAFT,
    SUBMITTED,
    UNDER_REVIEW,
    APPROVED,
    REJECTED,
    PUBLISHED,
    PAUSED,
    SUSPENDED,
    ARCHIVED;

    /** Statuses in which a listing has passed review and stays approved. */
    static final Set<ChargerStatus> LIVE = EnumSet.of(APPROVED, PUBLISHED, PAUSED);

    /** The listing (fields and photos) may be edited. */
    boolean editable() {
        return this == DRAFT || this == REJECTED || LIVE.contains(this);
    }

    /** Edits may leave required fields empty until the listing is submitted. */
    boolean allowsIncomplete() {
        return this == DRAFT || this == REJECTED;
    }
}
