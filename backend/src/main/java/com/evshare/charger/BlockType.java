package com.evshare.charger;

/** Why a period is blocked ({@code charger_blocked_periods.block_type}). Both make the charger unbookable. */
public enum BlockType {
    /** A host-blocked date or time range (maintenance, personal use, ...). */
    BLOCKED,
    /** A holiday. */
    HOLIDAY
}
