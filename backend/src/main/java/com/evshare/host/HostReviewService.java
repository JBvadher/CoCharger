package com.evshare.host;

import com.evshare.common.api.PageResponse;
import com.evshare.common.audit.AuditLogService;
import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import com.evshare.security.CurrentUser;
import com.evshare.user.ProfileResponse;
import com.evshare.user.ProfileService;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Admin review of host applications, the minimum needed to complete onboarding (the admin UI
 * comes later): review queue, application details, viewing a submitted document, and the
 * transitions SUBMITTED → UNDER_REVIEW → VERIFIED | REJECTED and VERIFIED ⇄ SUSPENDED. Every
 * action is written to the admin audit log in the same transaction. Admins cannot review their
 * own host application. After a decision the documents' files are deleted (only type and last
 * 4 characters stay as evidence).
 */
@Service
class HostReviewService {

    static final Set<HostStatus> QUEUE = EnumSet.of(HostStatus.SUBMITTED, HostStatus.UNDER_REVIEW);

    private final HostProfileRepository hosts;
    private final HostVerificationRepository verifications;
    private final VerificationDocuments documents;
    private final HostViews views;
    private final ProfileService profiles;
    private final AuditLogService audit;
    private final Clock clock;

    HostReviewService(HostProfileRepository hosts, HostVerificationRepository verifications,
                      VerificationDocuments documents, HostViews views, ProfileService profiles,
                      AuditLogService audit, Clock clock) {
        this.hosts = hosts;
        this.verifications = verifications;
        this.documents = documents;
        this.views = views;
        this.profiles = profiles;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    PageResponse<AdminHostSummaryResponse> list(Set<HostStatus> statuses, int page, int size) {
        Set<HostStatus> filter = statuses == null || statuses.isEmpty() ? QUEUE : statuses;
        var found = hosts.findByStatusIn(filter, PageRequest.of(page, size,
                Sort.by(Sort.Order.asc("submittedAt").nullsLast(), Sort.Order.asc("id"))));
        return PageResponse.from(found, host -> {
            ProfileResponse profile = profiles.get(host.getUserId());
            return new AdminHostSummaryResponse(host.getId(), host.getUserId(), profile.email(), profile.fullName(),
                    host.getHostType(), host.getDisplayName(), host.getLegalName(), host.getStatus(),
                    host.getSubmittedAt(), host.getReviewedAt());
        });
    }

    @Transactional(readOnly = true)
    AdminHostDetailResponse get(long hostProfileId) {
        return detail(hosts.findById(hostProfileId).orElseThrow(HostReviewService::notFound));
    }

    @Transactional
    Document document(CurrentUser admin, long hostProfileId, long verificationId, String ipAddress) {
        HostProfile host = hosts.findById(hostProfileId).orElseThrow(HostReviewService::notFound);
        HostVerification row = verifications.findByIdAndHostProfileId(verificationId, host.getId())
                .filter(v -> v.getDocumentStorageKey() != null)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "No document is on file for this check."));
        audit.record(admin.id(), "HOST_DOCUMENT_VIEWED", "HOST_VERIFICATION", row.getId(), null, ipAddress);
        String extension = switch (row.getDocumentContentType()) {
            case VerificationDocuments.PDF -> "pdf";
            case VerificationDocuments.PNG -> "png";
            default -> "jpg";
        };
        return new Document(documents.read(row.getDocumentStorageKey()), row.getDocumentContentType(),
                row.getType().name().toLowerCase() + "-" + row.getId() + "." + extension);
    }

    @Transactional
    AdminHostDetailResponse startReview(CurrentUser admin, long hostProfileId, String ipAddress) {
        HostProfile host = lockForDecision(admin, hostProfileId, EnumSet.of(HostStatus.SUBMITTED));
        host.startReview(admin.id(), now());
        audit.record(admin.id(), "HOST_REVIEW_STARTED", "HOST_PROFILE", host.getId(), null, ipAddress);
        return saved(host);
    }

    @Transactional
    AdminHostDetailResponse approve(CurrentUser admin, long hostProfileId, String ipAddress) {
        HostProfile host = lockForDecision(admin, hostProfileId, EnumSet.of(HostStatus.UNDER_REVIEW));
        Instant now = now();
        for (HostVerification row : verifications.findByHostProfileIdAndStatus(host.getId(),
                VerificationStatus.PENDING)) {
            row.approve(admin.id(), now);
            documents.deleteAfterCommit(row.getDocumentStorageKey());
            row.clearDocument();
        }
        host.approve(admin.id(), now);
        audit.record(admin.id(), "HOST_VERIFIED", "HOST_PROFILE", host.getId(), null, ipAddress);
        return saved(host);
    }

    @Transactional
    AdminHostDetailResponse reject(CurrentUser admin, long hostProfileId, String reason, String ipAddress) {
        HostProfile host = lockForDecision(admin, hostProfileId, QUEUE);
        Instant now = now();
        for (HostVerification row : verifications.findByHostProfileIdAndStatus(host.getId(),
                VerificationStatus.PENDING)) {
            row.reject(admin.id(), reason, now);
            documents.deleteAfterCommit(row.getDocumentStorageKey());
            row.clearDocument();
        }
        host.reject(admin.id(), reason, now);
        audit.record(admin.id(), "HOST_REJECTED", "HOST_PROFILE", host.getId(), reason, ipAddress);
        return saved(host);
    }

    @Transactional
    AdminHostDetailResponse suspend(CurrentUser admin, long hostProfileId, String reason, String ipAddress) {
        HostProfile host = lockForDecision(admin, hostProfileId, EnumSet.of(HostStatus.VERIFIED));
        host.suspend(reason, now());
        audit.record(admin.id(), "HOST_SUSPENDED", "HOST_PROFILE", host.getId(), reason, ipAddress);
        return saved(host);
    }

    @Transactional
    AdminHostDetailResponse reinstate(CurrentUser admin, long hostProfileId, String reason, String ipAddress) {
        HostProfile host = lockForDecision(admin, hostProfileId, EnumSet.of(HostStatus.SUSPENDED));
        host.reinstate();
        audit.record(admin.id(), "HOST_REINSTATED", "HOST_PROFILE", host.getId(), reason, ipAddress);
        return saved(host);
    }

    private HostProfile lockForDecision(CurrentUser admin, long hostProfileId, Set<HostStatus> allowed) {
        HostProfile host = hosts.lockById(hostProfileId).orElseThrow(HostReviewService::notFound);
        if (host.getUserId() == admin.id()) {
            throw new ApiException(ErrorCode.SELF_ACTION_NOT_ALLOWED,
                    "You cannot review or change your own host application.");
        }
        if (!allowed.contains(host.getStatus())) {
            throw new ApiException(ErrorCode.HOST_STATUS_CONFLICT,
                    "This action is not possible while the host is " + host.getStatus() + ".");
        }
        return host;
    }

    private AdminHostDetailResponse saved(HostProfile host) {
        return detail(hosts.saveAndFlush(host));
    }

    private AdminHostDetailResponse detail(HostProfile host) {
        ProfileResponse profile = profiles.get(host.getUserId());
        return new AdminHostDetailResponse(new AdminHostDetailResponse.Account(host.getUserId(), profile.email(),
                profile.fullName(), profile.phone(), profile.phoneVerified()), views.view(host));
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static ApiException notFound() {
        return new ApiException(ErrorCode.NOT_FOUND, "Host application not found.");
    }

    record Document(byte[] content, String contentType, String fileName) {
    }
}
