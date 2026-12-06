package com.evshare.host;

import com.evshare.address.AddressDirectory;
import com.evshare.address.AddressResponse;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;

/** Builds {@link HostOnboardingResponse} and the onboarding progress shared by host and admin views. */
@Component
class HostViews {

    private final HostVerificationRepository verifications;
    private final AddressDirectory addresses;
    private final HostProperties properties;

    HostViews(HostVerificationRepository verifications, AddressDirectory addresses, HostProperties properties) {
        this.verifications = verifications;
        this.addresses = addresses;
        this.properties = properties;
    }

    HostOnboardingResponse view(HostProfile host) {
        List<HostVerification> rows = verifications.findByHostProfileIdOrderByIdAsc(host.getId());
        AddressResponse address = address(host);
        HostOnboardingResponse.Payout payout = host.hasPayoutDetails()
                ? new HostOnboardingResponse.Payout(host.getPayoutAccountHolder(), host.getPayoutBankName(),
                "XXXXXX" + host.getPayoutAccountLast4(), host.getPayoutIfsc())
                : null;
        HostOnboardingResponse.Agreement agreement = new HostOnboardingResponse.Agreement(
                properties.agreementVersion(), host.getAgreementVersion(), host.getTermsAcceptedAt(),
                agreementUpToDate(host));
        List<HostOnboardingResponse.Verification> items = rows.stream()
                .map(v -> new HostOnboardingResponse.Verification(v.getId(), v.getType(), v.getStatus(),
                        v.getDocumentType(), v.getDocumentLast4(), v.getDocumentStorageKey() != null,
                        v.getSubmittedAt(), v.getReviewedAt(), v.getRejectionReason()))
                .toList();
        return new HostOnboardingResponse(host.getId(), host.getUserId(), host.getStatus(), host.getHostType(),
                host.getDisplayName(), host.getBio(),
                new HostOnboardingResponse.Business(host.getLegalName(), host.getGstin(), address),
                payout, agreement, items, progress(host, rows, address), host.getSubmittedAt(), host.getReviewedAt(),
                host.getRejectionReason(), host.getActivatedAt(), host.getSuspendedAt(), host.getSuspensionReason(),
                host.getCreatedAt(), host.getUpdatedAt());
    }

    /** Steps the host still has to complete before submitting (empty = ready to submit). */
    List<OnboardingStep> missingBeforeSubmit(HostProfile host) {
        List<HostVerification> rows = verifications.findByHostProfileIdOrderByIdAsc(host.getId());
        HostOnboardingResponse.Progress progress = progress(host, rows, address(host));
        return progress.steps().stream()
                .filter(s -> s.step().ordinal() < OnboardingStep.SUBMISSION.ordinal() && !s.complete())
                .map(HostOnboardingResponse.Step::step).toList();
    }

    boolean agreementUpToDate(HostProfile host) {
        return host.getTermsAcceptedAt() != null && properties.agreementVersion().equals(host.getAgreementVersion());
    }

    private AddressResponse address(HostProfile host) {
        return host.getAddressId() == null ? null
                : addresses.findLiveAddress(host.getUserId(), host.getAddressId()).orElse(null);
    }

    private HostOnboardingResponse.Progress progress(HostProfile host, List<HostVerification> rows,
                                                     AddressResponse address) {
        boolean business = host.getHostType() == HostType.BUSINESS;
        boolean afterSubmit = host.getStatus() != HostStatus.DRAFT && host.getStatus() != HostStatus.REJECTED;
        boolean verified = host.getActivatedAt() != null
                && (host.getStatus() == HostStatus.VERIFIED || host.getStatus() == HostStatus.SUSPENDED);

        List<HostOnboardingResponse.Step> steps = new ArrayList<>();
        steps.add(step(OnboardingStep.HOST_PROFILE, true));
        steps.add(step(OnboardingStep.BUSINESS_DETAILS,
                address != null && (!business || host.getLegalName() != null)));
        steps.add(step(OnboardingStep.IDENTITY_DOCUMENT, hasDocument(rows, VerificationType.IDENTITY)));
        if (business) {
            steps.add(step(OnboardingStep.BUSINESS_DOCUMENT,
                    hasDocument(rows, VerificationType.BUSINESS_REGISTRATION)));
        }
        steps.add(step(OnboardingStep.PAYOUT_DETAILS, host.hasPayoutDetails()));
        steps.add(step(OnboardingStep.HOST_AGREEMENT, agreementUpToDate(host) || (afterSubmit
                && host.getTermsAcceptedAt() != null)));
        steps.add(step(OnboardingStep.SUBMISSION, afterSubmit));
        steps.add(step(OnboardingStep.VERIFICATION, verified));

        int completed = (int) steps.stream().filter(HostOnboardingResponse.Step::complete).count();
        OnboardingStep next = steps.stream().filter(s -> !s.complete()).map(HostOnboardingResponse.Step::step)
                .findFirst().orElse(null);
        boolean canSubmit = host.getStatus().editable() && steps.stream()
                .filter(s -> s.step().ordinal() < OnboardingStep.SUBMISSION.ordinal())
                .allMatch(HostOnboardingResponse.Step::complete);
        return new HostOnboardingResponse.Progress(List.copyOf(steps), completed, steps.size(),
                completed * 100 / steps.size(), next, canSubmit);
    }

    private static final Set<VerificationStatus> CURRENT = EnumSet.of(VerificationStatus.PENDING,
            VerificationStatus.APPROVED);

    /**
     * A document counts when it is approved, or pending with the file still on record. After a
     * rejection all pending checks are rejected and their files deleted, so documents are uploaded again.
     */
    private static boolean hasDocument(List<HostVerification> rows, VerificationType type) {
        return rows.stream().anyMatch(v -> v.getType() == type && CURRENT.contains(v.getStatus())
                && (v.getStatus() == VerificationStatus.APPROVED || v.getDocumentStorageKey() != null));
    }

    private static HostOnboardingResponse.Step step(OnboardingStep step, boolean complete) {
        return new HostOnboardingResponse.Step(step, complete);
    }
}
