package com.evshare.auth;

import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorResponseFactory;
import com.evshare.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Public authentication endpoints (docs/api-conventions.md §3, FR-AUTH-01..06). */
@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentication")
class AuthController {

    private final AuthService auth;
    private final EmailVerificationService emailVerification;
    private final PasswordResetService passwordReset;
    private final RefreshCookies cookies;
    private final RequestOriginVerifier origins;
    private final ErrorResponseFactory errors;

    AuthController(AuthService auth, EmailVerificationService emailVerification, PasswordResetService passwordReset,
                   RefreshCookies cookies, RequestOriginVerifier origins, ErrorResponseFactory errors) {
        this.errors = errors;
        this.auth = auth;
        this.emailVerification = emailVerification;
        this.passwordReset = passwordReset;
        this.cookies = cookies;
        this.origins = origins;
    }

    @Operation(summary = "Register an account (DRIVER role, email verification pending)")
    @PostMapping("/register")
    ResponseEntity<AccountResponse> register(@Valid @RequestBody RegisterRequest request, HttpServletRequest http) {
        return ResponseEntity.status(HttpStatus.CREATED).body(auth.register(request, http.getRemoteAddr()));
    }

    @Operation(summary = "Log in; returns an access token and sets the HttpOnly refresh cookie")
    @PostMapping("/login")
    ResponseEntity<AuthTokenResponse> login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        origins.verify(http);
        AuthService.LoginResult result = auth.login(request, http.getRemoteAddr(), http.getHeader(HttpHeaders.USER_AGENT));
        return withCookie(result);
    }

    @Operation(summary = "Exchange the refresh cookie for a new access token (the cookie is rotated)")
    @PostMapping("/refresh")
    ResponseEntity<?> refresh(HttpServletRequest http) {
        origins.verify(http);
        try {
            return withCookie(auth.refresh(cookies.read(http)));
        } catch (ApiException e) {
            // The cookie is useless now: remove it so the browser stops sending it.
            return ResponseEntity.status(e.code().status())
                    .header(HttpHeaders.SET_COOKIE, cookies.clear().toString())
                    .body(errors.create(e.code(), e.getMessage(), e.fieldErrors(), e.details()));
        }
    }

    @Operation(summary = "Log out this session; clears the refresh cookie")
    @PostMapping("/logout")
    ResponseEntity<Void> logout(HttpServletRequest http) {
        origins.verify(http);
        auth.logout(cookies.read(http));
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookies.clear().toString()).build();
    }

    @Operation(summary = "Log out every session of the current user", security = @SecurityRequirement(name = "bearer"))
    @PostMapping("/logout-all")
    ResponseEntity<Void> logoutAll(@AuthenticationPrincipal CurrentUser caller, HttpServletRequest http) {
        origins.verify(http);
        auth.logoutAll(caller);
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookies.clear().toString()).build();
    }

    @Operation(summary = "Verify the email address with the token from the emailed link")
    @PostMapping("/verify-email")
    ResponseEntity<Void> verifyEmail(@Valid @RequestBody TokenRequest request) {
        emailVerification.verify(request.token());
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "Send a new verification email (same response whether or not the account exists)")
    @PostMapping("/verify-email/resend")
    ResponseEntity<Void> resendVerification(@Valid @RequestBody EmailRequest request) {
        emailVerification.resend(request.email());
        return ResponseEntity.accepted().build();
    }

    @Operation(summary = "Request a password reset email (same response whether or not the account exists)")
    @PostMapping("/password-reset/request")
    ResponseEntity<Void> requestPasswordReset(@Valid @RequestBody EmailRequest request, HttpServletRequest http) {
        passwordReset.request(request.email(), http.getRemoteAddr());
        return ResponseEntity.accepted().build();
    }

    @Operation(summary = "Set a new password with the token from the emailed link; ends all sessions")
    @PostMapping("/password-reset/confirm")
    ResponseEntity<Void> confirmPasswordReset(@Valid @RequestBody PasswordResetConfirmRequest request) {
        passwordReset.confirm(request.token(), request.newPassword());
        return ResponseEntity.noContent().build();
    }

    private ResponseEntity<AuthTokenResponse> withCookie(AuthService.LoginResult result) {
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookies.create(result.rawRefreshToken()).toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(result.body());
    }
}
