package com.evshare.host;

import com.evshare.address.AddressResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

/**
 * Host onboarding as the host (or an admin) sees it. Never contains the payout account number,
 * full document numbers or document files.
 */
public record HostOnboardingResponse(
        long hostProfileId,
        long userId,
        HostStatus status,
        HostType hostType,
        String displayName,
        String bio,
        Business business,
        Payout payout,
        Agreement agreement,
        List<Verification> verifications,
        Progress progress,
        Instant submittedAt,
        Instant reviewedAt,
        @Schema(description = "Why the last submission was rejected (status REJECTED)") String rejectionReason,
        @Schema(description = "When the host was first verified") Instant verifiedAt,
        Instant suspendedAt,
        String suspensionReason,
        Instant createdAt,
        Instant updatedAt) {

    public record Business(String legalName, String gstin,
                           @Schema(description = "The host address; null until chosen or if it was deleted")
                           AddressResponse address) {
    }

    public record Payout(String accountHolderName, String bankName,
                         @Schema(example = "XXXXXX1234") String accountNumberMasked, String ifsc) {
    }

    public record Agreement(String currentVersion, String acceptedVersion, Instant acceptedAt, boolean upToDate) {
    }

    public record Verification(long id, VerificationType type, VerificationStatus status, DocumentType documentType,
                               @Schema(description = "Last 4 characters of the document or account number")
                               String last4,
                               @Schema(description = "An encrypted file is held for review; deleted after the decision")
                               boolean documentOnFile,
                               Instant submittedAt, Instant reviewedAt, String rejectionReason) {
    }

    public record Step(OnboardingStep step, boolean complete) {
    }

    public record Progress(List<Step> steps, int completedSteps, int totalSteps, int percent,
                           @Schema(description = "First incomplete step; null when verified") OnboardingStep nextStep,
                           boolean canSubmit) {
    }
}
