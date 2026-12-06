package com.evshare.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import jakarta.persistence.EntityManager;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ProfileServiceTest {

    final UserProfileRepository profiles = mock(UserProfileRepository.class);
    final UserRepository users = mock(UserRepository.class);
    final ProfileService service = new ProfileService(profiles, users, mock(EntityManager.class));

    @ParameterizedTest
    @CsvSource({
            "'+91 98765 43210', +919876543210",
            "+91-98765-43210, +919876543210",
            "'(+44) 20 7946 0958', +442079460958",
            "0091 9876543210, +919876543210",
            "' +14155550123 ', +14155550123"})
    void phoneNumbersAreNormalisedToE164(String input, String expected) {
        assertThat(ProfileService.normalizePhone(input)).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"9876543210", "+0123456789", "+91 98765 4321O", "+12345", "+1234567890123456", "phone"})
    void invalidPhoneNumbersAreRejectedAsFieldErrors(String input) {
        assertThatThrownBy(() -> ProfileService.normalizePhone(input))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_FAILED);
                    assertThat(e.fieldErrors()).singleElement()
                            .satisfies(f -> assertThat(f.code()).isEqualTo("INVALID_PHONE"));
                });
    }

    @Test
    void photoKeysMustBeInTheCallersOwnNamespace() {
        String uuid = "3f2a1c9e-8d4b-4e7a-9c1d-2b5e6f7a8b9c";
        assertThat(ProfileService.isOwnPhotoKey(42, "avatars/42/" + uuid + ".jpg")).isTrue();
        assertThat(ProfileService.isOwnPhotoKey(42, "avatars/43/" + uuid + ".jpg")).as("other user").isFalse();
        assertThat(ProfileService.isOwnPhotoKey(4, "avatars/42/" + uuid + ".jpg")).as("prefix trick").isFalse();
        assertThat(ProfileService.isOwnPhotoKey(42, "avatars/42/../43/" + uuid + ".jpg")).isFalse();
        assertThat(ProfileService.isOwnPhotoKey(42, "chargers/42/" + uuid + ".jpg")).isFalse();
        assertThat(ProfileService.isOwnPhotoKey(42, "avatars/42/" + uuid + ".png")).isFalse();
        assertThat(ProfileService.isOwnPhotoKey(42, "https://evil.example/" + uuid + ".jpg")).isFalse();
    }

    @Test
    void foreignPhotoKeyIsRejectedBeforeAnythingIsLoaded() {
        assertThatThrownBy(() -> service.setPhoto(1, new ProfilePhotoRequest(
                "avatars/2/3f2a1c9e-8d4b-4e7a-9c1d-2b5e6f7a8b9c.jpg")))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.fieldErrors().getFirst().code()).isEqualTo("INVALID_PHOTO_KEY"));
    }

    @Test
    void changingThePhoneNumberClearsItsVerification() {
        UserProfile profile = new UserProfile(1L, "Asha");
        profile.changePhone("+919876543210");
        org.springframework.test.util.ReflectionTestUtils.setField(profile, "phoneVerifiedAt", java.time.Instant.EPOCH);
        profile.changePhone("+919876543210");
        assertThat(profile.isPhoneVerified()).as("same number keeps verification").isTrue();
        profile.changePhone("+919999999999");
        assertThat(profile.isPhoneVerified()).isFalse();
    }

    @Test
    void personalInfoTrimsNameClearsBlankCityAndKeepsLocaleWhenOmitted() {
        UserProfile profile = new UserProfile(1L, "Asha");
        profile.updatePersonalInfo("x", "Pune", "hi-IN");
        when(profiles.findById(1L)).thenReturn(Optional.of(profile));
        when(users.findById(1L)).thenReturn(Optional.of(new User("asha@evshare.test", "hash")));
        ProfileResponse response = service.updatePersonalInfo(1, new UpdateProfileRequest("  Asha Rao ", "  ", null));
        verify(profiles).saveAndFlush(profile);
        assertThat(response.fullName()).isEqualTo("Asha Rao");
        assertThat(response.city()).isNull();
        assertThat(response.preferredLocale()).isEqualTo("hi-IN");
        assertThat(response.email()).isEqualTo("asha@evshare.test");
    }

    @Test
    void missingProfileIsNotFound() {
        when(profiles.findById(5L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.get(5))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.NOT_FOUND));
    }

    @Test
    void newProfilesDefaultToIndianEnglish() {
        assertThat(new UserProfile(1L, "Asha").getPreferredLocale()).isEqualTo("en-IN");
    }
}
