package com.evshare.host;

import com.evshare.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Host capability of the caller's own account. */
@RestController
@RequestMapping("/api/v1/users/me/host-capability")
@Tag(name = "Users")
@SecurityRequirement(name = "bearer")
class HostCapabilityController {

    private final HostCapabilityService hosts;

    HostCapabilityController(HostCapabilityService hosts) {
        this.hosts = hosts;
    }

    @Operation(summary = "My host capability (404 when not enabled)")
    @GetMapping
    HostCapabilityResponse get(@AuthenticationPrincipal CurrentUser caller) {
        return hosts.get(caller.id());
    }

    @Operation(summary = "Enable host capability on my driver account; adds the HOST role, keeps DRIVER")
    @PostMapping
    HostCapabilityResponse enable(@AuthenticationPrincipal CurrentUser caller,
                                  @Valid @RequestBody EnableHostRequest request) {
        return hosts.enable(caller, request);
    }
}
