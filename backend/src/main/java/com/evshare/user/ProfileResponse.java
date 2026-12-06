package com.evshare.user;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/**
 * The profile as its owner (or an admin) sees it. Contains no credentials or verification
 * secrets: only whether the phone number has been verified.
 */
public record ProfileResponse(
        long userId,
        @Schema(description = "Read-only in the MVP (FR-PROF-01)") String email,
        String fullName,
        @Schema(description = "E.164 mobile number, e.g. +919876543210") String phone,
        boolean phoneVerified,
        String city,
        @Schema(example = "en-IN") String preferredLocale,
        @Schema(description = "Storage key of the profile photo, or null") String photoKey,
        Instant updatedAt) {

    static ProfileResponse of(UserProfile profile, String email) {
        return new ProfileResponse(profile.getUserId(), email, profile.getFullName(), profile.getPhoneE164(),
                profile.isPhoneVerified(), profile.getCity(), profile.getPreferredLocale(),
                profile.getAvatarStorageKey(), profile.getUpdatedAt());
    }
}
