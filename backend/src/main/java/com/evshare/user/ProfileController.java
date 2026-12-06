package com.evshare.user;

import com.evshare.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The caller's own profile. There is no user id in these paths: only the caller's profile is reachable. */
@RestController
@RequestMapping("/api/v1/profile")
@Tag(name = "Profile")
@SecurityRequirement(name = "bearer")
class ProfileController {

    private final ProfileService profiles;

    ProfileController(ProfileService profiles) {
        this.profiles = profiles;
    }

    @Operation(summary = "My profile")
    @GetMapping
    ProfileResponse get(@AuthenticationPrincipal CurrentUser caller) {
        return profiles.get(caller.id());
    }

    @Operation(summary = "Update my personal information (name, city, language)")
    @PutMapping
    ProfileResponse update(@AuthenticationPrincipal CurrentUser caller,
                           @Valid @RequestBody UpdateProfileRequest request) {
        return profiles.updatePersonalInfo(caller.id(), request);
    }

    @Operation(summary = "Update my mobile number; a changed number becomes unverified")
    @PutMapping("/phone")
    ProfileResponse updatePhone(@AuthenticationPrincipal CurrentUser caller,
                                @Valid @RequestBody UpdatePhoneRequest request) {
        return profiles.updatePhone(caller.id(), request);
    }

    @Operation(summary = "Set my profile photo reference")
    @PutMapping("/photo")
    ProfileResponse setPhoto(@AuthenticationPrincipal CurrentUser caller,
                             @Valid @RequestBody ProfilePhotoRequest request) {
        return profiles.setPhoto(caller.id(), request);
    }

    @Operation(summary = "Remove my profile photo reference")
    @DeleteMapping("/photo")
    ProfileResponse removePhoto(@AuthenticationPrincipal CurrentUser caller) {
        return profiles.removePhoto(caller.id());
    }
}
