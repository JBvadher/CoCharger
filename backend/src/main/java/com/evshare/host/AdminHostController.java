package com.evshare.host;

import com.evshare.common.api.PageResponse;
import com.evshare.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.Set;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Admin review of host applications (API only; the admin UI comes in a later phase). */
@RestController
@RequestMapping("/api/v1/admin/hosts")
@Tag(name = "Admin: host verification")
@SecurityRequirement(name = "bearer")
@PreAuthorize("hasRole('ADMIN')")
@Validated
class AdminHostController {

    private final HostReviewService reviews;

    AdminHostController(HostReviewService reviews) {
        this.reviews = reviews;
    }

    @Operation(summary = "Host applications, oldest submission first (default: SUBMITTED and UNDER_REVIEW)")
    @GetMapping
    PageResponse<AdminHostSummaryResponse> list(
            @Parameter(description = "One or more statuses") @RequestParam(required = false) Set<HostStatus> status,
            @RequestParam(defaultValue = "0") @Min(0) @Max(10_000) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return reviews.list(status, page, size);
    }

    @Operation(summary = "A host application with the owner's contact details")
    @GetMapping("/{hostProfileId}")
    AdminHostDetailResponse get(@PathVariable long hostProfileId) {
        return reviews.get(hostProfileId);
    }

    @Operation(summary = "Download a submitted verification document (audited; available until the decision)")
    @GetMapping("/{hostProfileId}/verifications/{verificationId}/document")
    ResponseEntity<byte[]> document(@AuthenticationPrincipal CurrentUser admin, @PathVariable long hostProfileId,
                                    @PathVariable long verificationId, HttpServletRequest http) {
        HostReviewService.Document document = reviews.document(admin, hostProfileId, verificationId,
                http.getRemoteAddr());
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(document.contentType()))
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(document.fileName()).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(document.content());
    }

    @Operation(summary = "Start reviewing a submitted application (SUBMITTED → UNDER_REVIEW)")
    @PostMapping("/{hostProfileId}/start-review")
    AdminHostDetailResponse startReview(@AuthenticationPrincipal CurrentUser admin, @PathVariable long hostProfileId,
                                        HttpServletRequest http) {
        return reviews.startReview(admin, hostProfileId, http.getRemoteAddr());
    }

    @Operation(summary = "Verify the host (UNDER_REVIEW → VERIFIED); document files are deleted")
    @PostMapping("/{hostProfileId}/approve")
    AdminHostDetailResponse approve(@AuthenticationPrincipal CurrentUser admin, @PathVariable long hostProfileId,
                                    HttpServletRequest http) {
        return reviews.approve(admin, hostProfileId, http.getRemoteAddr());
    }

    @Operation(summary = "Reject the application with a reason shown to the host (SUBMITTED/UNDER_REVIEW → REJECTED)")
    @PostMapping("/{hostProfileId}/reject")
    AdminHostDetailResponse reject(@AuthenticationPrincipal CurrentUser admin, @PathVariable long hostProfileId,
                                   @Valid @RequestBody ReasonRequest request, HttpServletRequest http) {
        return reviews.reject(admin, hostProfileId, request.reason().trim(), http.getRemoteAddr());
    }

    @Operation(summary = "Suspend a verified host; the account keeps its driver capability (VERIFIED → SUSPENDED)")
    @PostMapping("/{hostProfileId}/suspend")
    AdminHostDetailResponse suspend(@AuthenticationPrincipal CurrentUser admin, @PathVariable long hostProfileId,
                                    @Valid @RequestBody ReasonRequest request, HttpServletRequest http) {
        return reviews.suspend(admin, hostProfileId, request.reason().trim(), http.getRemoteAddr());
    }

    @Operation(summary = "Lift a host suspension (SUSPENDED → VERIFIED)")
    @PostMapping("/{hostProfileId}/reinstate")
    AdminHostDetailResponse reinstate(@AuthenticationPrincipal CurrentUser admin, @PathVariable long hostProfileId,
                                      @Valid @RequestBody ReasonRequest request, HttpServletRequest http) {
        return reviews.reinstate(admin, hostProfileId, request.reason().trim(), http.getRemoteAddr());
    }
}
