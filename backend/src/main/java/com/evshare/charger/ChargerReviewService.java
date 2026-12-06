package com.evshare.charger;

import com.evshare.common.api.PageResponse;
import com.evshare.common.audit.AuditLogService;
import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import com.evshare.host.HostDirectory;
import com.evshare.host.HostDirectory.HostInfo;
import com.evshare.security.CurrentUser;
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
 * Admin moderation of charger listings, as far as the listing workflow needs it (the admin UI
 * comes later): review queue, listing details and photos, SUBMITTED → UNDER_REVIEW → APPROVED |
 * REJECTED, suspension and reinstatement, editing and archiving any listing. Every action is
 * written to the admin audit log in the same transaction. Admins cannot moderate their own
 * listings.
 */
@Service
class ChargerReviewService {

    static final Set<ChargerStatus> QUEUE = EnumSet.of(ChargerStatus.SUBMITTED, ChargerStatus.UNDER_REVIEW);

    private final ChargerRepository chargers;
    private final ChargerListingService listings;
    private final ChargerViews views;
    private final HostDirectory hosts;
    private final AuditLogService audit;
    private final Clock clock;

    ChargerReviewService(ChargerRepository chargers, ChargerListingService listings, ChargerViews views,
                         HostDirectory hosts, AuditLogService audit, Clock clock) {
        this.chargers = chargers;
        this.listings = listings;
        this.views = views;
        this.hosts = hosts;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    PageResponse<ChargerListingSummary> list(Set<ChargerStatus> statuses, int page, int size) {
        Set<ChargerStatus> filter = statuses == null || statuses.isEmpty() ? QUEUE : statuses;
        var found = chargers.findByStatusIn(filter, PageRequest.of(page, size,
                Sort.by(Sort.Order.asc("submittedAt").nullsLast(), Sort.Order.asc("id"))));
        return PageResponse.from(found, c -> views.summary(c, ownerOf(c).userId()));
    }

    @Transactional(readOnly = true)
    ChargerListingResponse get(long chargerId) {
        return views.detail(load(chargerId));
    }

    @Transactional(readOnly = true)
    ChargerListingService.Photo photo(long chargerId, long photoId) {
        return listings.photoOf(load(chargerId), photoId);
    }

    @Transactional
    ChargerListingResponse update(CurrentUser admin, long chargerId, ChargerListingRequest request,
                                  String ipAddress) {
        ListingValues values = listings.normalize(request);
        Charger charger = lock(chargerId);
        listings.applyChanges(charger, ownerOf(charger).userId(), values, admin.id());
        audit.record(admin.id(), "CHARGER_UPDATED", "CHARGER", charger.getId(), null, ipAddress);
        return listings.saved(charger);
    }

    @Transactional
    ChargerListingResponse startReview(CurrentUser admin, long chargerId, String ipAddress) {
        Charger charger = lockForDecision(admin, chargerId, EnumSet.of(ChargerStatus.SUBMITTED), "reviewed");
        charger.startReview(admin.id(), now());
        audit.record(admin.id(), "CHARGER_REVIEW_STARTED", "CHARGER", charger.getId(), null, ipAddress);
        return listings.saved(charger);
    }

    /** UNDER_REVIEW → APPROVED; the host then publishes it. */
    @Transactional
    ChargerListingResponse approve(CurrentUser admin, long chargerId, String ipAddress) {
        Charger charger = lockForDecision(admin, chargerId, EnumSet.of(ChargerStatus.UNDER_REVIEW), "approved");
        charger.approve(admin.id(), now());
        audit.record(admin.id(), "CHARGER_APPROVED", "CHARGER", charger.getId(), null, ipAddress);
        return listings.saved(charger);
    }

    @Transactional
    ChargerListingResponse reject(CurrentUser admin, long chargerId, String reason, String ipAddress) {
        Charger charger = lockForDecision(admin, chargerId, QUEUE, "rejected");
        charger.reject(admin.id(), reason, now());
        audit.record(admin.id(), "CHARGER_REJECTED", "CHARGER", charger.getId(), reason, ipAddress);
        return listings.saved(charger);
    }

    @Transactional
    ChargerListingResponse suspend(CurrentUser admin, long chargerId, String reason, String ipAddress) {
        Charger charger = lockForDecision(admin, chargerId, ChargerStatus.LIVE, "suspended");
        charger.suspend(admin.id(), reason, now());
        audit.record(admin.id(), "CHARGER_SUSPENDED", "CHARGER", charger.getId(), reason, ipAddress);
        return listings.saved(charger);
    }

    /** SUSPENDED → APPROVED; the host publishes it again when ready. */
    @Transactional
    ChargerListingResponse reinstate(CurrentUser admin, long chargerId, String reason, String ipAddress) {
        Charger charger = lockForDecision(admin, chargerId, EnumSet.of(ChargerStatus.SUSPENDED), "reinstated");
        charger.reinstate(admin.id(), now());
        audit.record(admin.id(), "CHARGER_REINSTATED", "CHARGER", charger.getId(), reason, ipAddress);
        return listings.saved(charger);
    }

    @Transactional
    ChargerListingResponse archive(CurrentUser admin, long chargerId, String reason, String ipAddress) {
        Charger charger = lock(chargerId);
        listings.archive(charger);
        audit.record(admin.id(), "CHARGER_ARCHIVED", "CHARGER", charger.getId(), reason, ipAddress);
        return listings.saved(charger);
    }

    private Charger lockForDecision(CurrentUser admin, long chargerId, Set<ChargerStatus> allowed, String action) {
        Charger charger = lock(chargerId);
        if (ownerOf(charger).userId() == admin.id()) {
            throw new ApiException(ErrorCode.SELF_ACTION_NOT_ALLOWED, "You cannot moderate your own listing.");
        }
        if (!allowed.contains(charger.getStatus())) {
            throw ChargerListingService.conflict(charger, action);
        }
        return charger;
    }

    private HostInfo ownerOf(Charger charger) {
        return hosts.findById(charger.getHostProfileId()).orElseThrow();
    }

    private Charger load(long chargerId) {
        return chargers.findById(chargerId).orElseThrow(ChargerListingService::notFound);
    }

    private Charger lock(long chargerId) {
        return chargers.lockById(chargerId).orElseThrow(ChargerListingService::notFound);
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
