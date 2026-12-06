package com.evshare.host;

import com.evshare.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.io.IOException;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** The caller's own host onboarding (HOST role, granted by "become a host"). */
@RestController
@RequestMapping("/api/v1/host/onboarding")
@Tag(name = "Host onboarding")
@SecurityRequirement(name = "bearer")
class HostOnboardingController {

    private final HostOnboardingService onboarding;

    HostOnboardingController(HostOnboardingService onboarding) {
        this.onboarding = onboarding;
    }

    @Operation(summary = "My onboarding status, details, verification checks and progress")
    @GetMapping
    HostOnboardingResponse get(@AuthenticationPrincipal CurrentUser caller) {
        return onboarding.get(caller.id());
    }

    @Operation(summary = "Set host type (INDIVIDUAL/BUSINESS), display name and bio")
    @PutMapping("/profile")
    HostOnboardingResponse profile(@AuthenticationPrincipal CurrentUser caller,
                                   @Valid @RequestBody HostProfileRequest request) {
        return onboarding.updateProfile(caller.id(), request);
    }

    @Operation(summary = "Set the host address (one of my addresses) and, for business hosts, the business")
    @PutMapping("/business-details")
    HostOnboardingResponse businessDetails(@AuthenticationPrincipal CurrentUser caller,
                                           @Valid @RequestBody BusinessDetailsRequest request) {
        return onboarding.updateBusinessDetails(caller.id(), request);
    }

    @Operation(summary = "Upload a verification document (PDF, JPEG or PNG, max 5 MB)",
            description = "Replaces a pending document of the same check. Only the document type and the last 4 "
                    + "characters of its number are stored; the file is encrypted and deleted after the review. "
                    + "For Aadhaar, upload the masked Aadhaar.")
    @PostMapping(path = "/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    HostOnboardingResponse uploadDocument(@AuthenticationPrincipal CurrentUser caller,
                                          @RequestParam DocumentType documentType,
                                          @Parameter(description = "Last 4 letters/digits of the document number")
                                          @RequestParam String documentLast4,
                                          @RequestPart("file") MultipartFile file) throws IOException {
        return onboarding.uploadDocument(caller.id(), documentType, documentLast4, file.getBytes());
    }

    @Operation(summary = "Set the payout bank account (stored encrypted, shown masked)")
    @PutMapping("/payout")
    HostOnboardingResponse payout(@AuthenticationPrincipal CurrentUser caller,
                                  @Valid @RequestBody PayoutDetailsRequest request) {
        return onboarding.updatePayout(caller.id(), request);
    }

    @Operation(summary = "Accept the current Host Agreement version")
    @PostMapping("/agreement")
    HostOnboardingResponse agreement(@AuthenticationPrincipal CurrentUser caller,
                                     @Valid @RequestBody AgreementRequest request, HttpServletRequest http) {
        return onboarding.acceptAgreement(caller.id(), request, http.getRemoteAddr());
    }

    @Operation(summary = "Submit my application for verification (DRAFT/REJECTED → SUBMITTED)")
    @PostMapping("/submit")
    HostOnboardingResponse submit(@AuthenticationPrincipal CurrentUser caller) {
        return onboarding.submit(caller.id());
    }
}
