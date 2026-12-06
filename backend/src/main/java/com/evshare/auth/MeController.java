package com.evshare.auth;

import com.evshare.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The signed-in account: identity, status, roles (profile fields come with the profile module). */
@RestController
@RequestMapping("/api/v1/me")
@Tag(name = "Authentication")
@SecurityRequirement(name = "bearer")
class MeController {

    private final AuthService auth;

    MeController(AuthService auth) {
        this.auth = auth;
    }

    @Operation(summary = "Current account and its roles")
    @GetMapping
    AccountResponse me(@AuthenticationPrincipal CurrentUser caller) {
        return AccountResponse.of(caller);
    }

    @Operation(summary = "Change password; other sessions are logged out, a new access token is returned")
    @PostMapping("/password")
    ResponseEntity<AuthTokenResponse> changePassword(@AuthenticationPrincipal CurrentUser caller,
                                                     @Valid @RequestBody ChangePasswordRequest request) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(auth.changePassword(caller, request).body());
    }
}
