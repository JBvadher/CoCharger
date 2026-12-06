package com.evshare.auth;

import com.evshare.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Password change in the {@code /users} API group. Same behaviour as {@code POST /api/v1/me/password}
 * (one implementation in {@link AuthService#changePassword}): current password required, other
 * sessions logged out, a new access token returned.
 */
@RestController
@Tag(name = "Users")
@SecurityRequirement(name = "bearer")
class AccountPasswordController {

    private final AuthService auth;

    AccountPasswordController(AuthService auth) {
        this.auth = auth;
    }

    @Operation(summary = "Change my password; other sessions are logged out, a new access token is returned")
    @PostMapping("/api/v1/users/me/password")
    ResponseEntity<AuthTokenResponse> changePassword(@AuthenticationPrincipal CurrentUser caller,
                                                     @Valid @RequestBody ChangePasswordRequest request) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(auth.changePassword(caller, request).body());
    }
}
