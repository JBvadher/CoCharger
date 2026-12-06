package com.evshare.user;

import com.evshare.common.api.PageResponse;
import com.evshare.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Accounts: {@code /users/me} for the caller, {@code /users/{userId}} for the owner or an admin,
 * the list for admins only. Password change and admin activation/deactivation on this path are
 * served by the auth module; host capability by the host module.
 */
@RestController
@RequestMapping("/api/v1/users")
@Tag(name = "Users")
@SecurityRequirement(name = "bearer")
class UserController {

    private final UserDirectoryService directory;

    UserController(UserDirectoryService directory) {
        this.directory = directory;
    }

    @Operation(summary = "Admin: search accounts by email or name, status and role")
    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    PageResponse<UserSummaryResponse> search(
            @Parameter(description = "Part of the email or full name") @RequestParam(required = false)
            @Size(max = 100) String q,
            @RequestParam(required = false) UserStatus status,
            @RequestParam(required = false) RoleCode role,
            @RequestParam(defaultValue = "0") @Min(0) @Max(10_000) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return directory.search(q, status, role, page, size);
    }

    @Operation(summary = "My account, roles and profile")
    @GetMapping("/me")
    UserResponse me(@AuthenticationPrincipal CurrentUser caller) {
        return directory.get(caller, caller.id());
    }

    @Operation(summary = "My roles")
    @GetMapping("/me/roles")
    UserRolesResponse myRoles(@AuthenticationPrincipal CurrentUser caller) {
        return directory.roles(caller, caller.id());
    }

    @Operation(summary = "One account (the owner or an admin)")
    @GetMapping("/{userId}")
    UserResponse get(@AuthenticationPrincipal CurrentUser caller, @PathVariable long userId) {
        return directory.get(caller, userId);
    }

    @Operation(summary = "Roles of one account (the owner or an admin)")
    @GetMapping("/{userId}/roles")
    UserRolesResponse roles(@AuthenticationPrincipal CurrentUser caller, @PathVariable long userId) {
        return directory.roles(caller, userId);
    }
}
