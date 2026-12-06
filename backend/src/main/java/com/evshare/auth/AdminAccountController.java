package com.evshare.auth;

import com.evshare.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin account activation/deactivation, served on both {@code /api/v1/admin/users/{userId}} and
 * the {@code /api/v1/users/{userId}} API group. ADMIN is required on both by {@code @PreAuthorize}
 * (the {@code /admin/**} URL rule also applies to the first).
 */
@RestController
@RequestMapping({"/api/v1/admin/users/{userId}", "/api/v1/users/{userId}"})
@Tag(name = "Admin: accounts")
@SecurityRequirement(name = "bearer")
@PreAuthorize("hasRole('ADMIN')")
class AdminAccountController {

    private final AccountStatusService accounts;

    AdminAccountController(AccountStatusService accounts) {
        this.accounts = accounts;
    }

    @Operation(summary = "Deactivate (suspend) an account; all its sessions end immediately")
    @PostMapping("/deactivate")
    AccountResponse deactivate(@AuthenticationPrincipal CurrentUser admin, @PathVariable long userId,
                               @Valid @RequestBody AccountStatusRequest request, HttpServletRequest http) {
        return accounts.deactivate(admin, userId, request.reason().trim(), http.getRemoteAddr());
    }

    @Operation(summary = "Reactivate a deactivated account")
    @PostMapping("/activate")
    AccountResponse activate(@AuthenticationPrincipal CurrentUser admin, @PathVariable long userId,
                             @Valid @RequestBody AccountStatusRequest request, HttpServletRequest http) {
        return accounts.activate(admin, userId, request.reason().trim(), http.getRemoteAddr());
    }
}
