package com.evshare.user;

import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import jakarta.persistence.EntityManager;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The caller's own profile (FR-PROF-01): personal information, mobile number and profile photo
 * reference. Every method works on the given user id only; controllers pass the authenticated
 * caller's id, so a user can never edit someone else's profile.
 */
@Service
public class ProfileService {

    static final Pattern E164 = Pattern.compile("^\\+[1-9][0-9]{6,14}$");
    private static final Pattern PHONE_SEPARATORS = Pattern.compile("[\\s.()\\-]");
    private static final Pattern PHOTO_FILE =
            Pattern.compile("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.jpg$");

    private final UserProfileRepository profiles;
    private final UserRepository users;
    private final EntityManager entityManager;

    ProfileService(UserProfileRepository profiles, UserRepository users, EntityManager entityManager) {
        this.profiles = profiles;
        this.users = users;
        this.entityManager = entityManager;
    }

    @Transactional(readOnly = true)
    public ProfileResponse get(long userId) {
        return ProfileResponse.of(load(userId), email(userId));
    }

    @Transactional
    public ProfileResponse updatePersonalInfo(long userId, UpdateProfileRequest request) {
        UserProfile profile = load(userId);
        profile.updatePersonalInfo(request.fullName().trim(), blankToNull(request.city()), request.preferredLocale());
        return saved(profile);
    }

    @Transactional
    public ProfileResponse updatePhone(long userId, UpdatePhoneRequest request) {
        UserProfile profile = load(userId);
        profile.changePhone(normalizePhone(request.phone()));
        return saved(profile);
    }

    @Transactional
    public ProfileResponse setPhoto(long userId, ProfilePhotoRequest request) {
        String key = request.photoKey().trim();
        if (!isOwnPhotoKey(userId, key)) {
            throw ApiException.invalidField("photoKey", "INVALID_PHOTO_KEY",
                    "Must be a photo stored for this account: avatars/{yourUserId}/{uuid}.jpg.");
        }
        UserProfile profile = load(userId);
        profile.changeAvatar(key);
        return saved(profile);
    }

    @Transactional
    public ProfileResponse removePhoto(long userId) {
        UserProfile profile = load(userId);
        profile.changeAvatar(null);
        return saved(profile);
    }

    /** The user's mobile number, used by modules that require one (FR-PROF-02). */
    @Transactional(readOnly = true)
    public Optional<String> phoneOf(long userId) {
        return profiles.findById(userId).map(UserProfile::getPhoneE164);
    }

    /** First word of the user's full name, the only name the other party of a booking sees. */
    @Transactional(readOnly = true)
    public Optional<String> firstNameOf(long userId) {
        return profiles.findById(userId).map(p -> p.getFullName().trim().split("\\s+")[0]);
    }

    /**
     * Strips common separators, reads a leading {@code 00} as {@code +} and checks E.164.
     * Numbers without a country code are rejected rather than guessed.
     */
    static String normalizePhone(String raw) {
        String phone = PHONE_SEPARATORS.matcher(raw.trim()).replaceAll("");
        if (phone.startsWith("00")) {
            phone = "+" + phone.substring(2);
        }
        if (!E164.matcher(phone).matches()) {
            throw ApiException.invalidField("phone", "INVALID_PHONE",
                    "Enter the number with its country code, e.g. +91 98765 43210.");
        }
        return phone;
    }

    static boolean isOwnPhotoKey(long userId, String key) {
        String prefix = "avatars/" + userId + "/";
        return key.startsWith(prefix) && PHOTO_FILE.matcher(key.substring(prefix.length())).matches();
    }

    private ProfileResponse saved(UserProfile profile) {
        profiles.saveAndFlush(profile);
        // updated_at is maintained by MySQL; re-read the row so the response shows the new value.
        entityManager.refresh(profile);
        return ProfileResponse.of(profile, email(profile.getUserId()));
    }

    private UserProfile load(long userId) {
        return profiles.findById(userId).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
    }

    private String email(long userId) {
        return users.findById(userId).map(User::getEmail).orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
