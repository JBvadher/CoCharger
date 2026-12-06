package com.evshare.host;

import com.evshare.address.AddressDirectory;
import com.evshare.common.crypto.DataCipher;
import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import com.evshare.user.ProfileService;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The host's own onboarding: profile and host type, business / address details, verification
 * documents, payout account, Host Agreement and submission for review. Every change locks the
 * host_profiles row so a host edit cannot interleave with an admin decision.
 * <p>
 * Editing rules: everything is editable in DRAFT and REJECTED; nothing during SUBMITTED and
 * UNDER_REVIEW ({@code HOST_ONBOARDING_LOCKED}) or SUSPENDED ({@code HOST_CAPABILITY_SUSPENDED});
 * a VERIFIED host may change only display name, bio and accept a newer agreement version.
 */
@Service
class HostOnboardingService {

    private static final Pattern ACCOUNT_NUMBER = Pattern.compile("[0-9]{9,18}");
    private static final Pattern IFSC = Pattern.compile("[A-Z]{4}0[A-Z0-9]{6}");
    private static final Pattern GSTIN = Pattern.compile("[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]");
    private static final Pattern LAST4 = Pattern.compile("[A-Z0-9]{4}");

    private final HostProfileRepository hosts;
    private final HostVerificationRepository verifications;
    private final HostViews views;
    private final VerificationDocuments documents;
    private final AddressDirectory addresses;
    private final ProfileService profiles;
    private final DataCipher cipher;
    private final HostProperties properties;
    private final JdbcTemplate jdbc;
    private final EntityManager entityManager;
    private final Clock clock;

    HostOnboardingService(HostProfileRepository hosts, HostVerificationRepository verifications, HostViews views,
                          VerificationDocuments documents, AddressDirectory addresses, ProfileService profiles,
                          DataCipher cipher, HostProperties properties, JdbcTemplate jdbc,
                          EntityManager entityManager, Clock clock) {
        this.hosts = hosts;
        this.verifications = verifications;
        this.views = views;
        this.documents = documents;
        this.addresses = addresses;
        this.profiles = profiles;
        this.cipher = cipher;
        this.properties = properties;
        this.jdbc = jdbc;
        this.entityManager = entityManager;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    HostOnboardingResponse get(long userId) {
        return views.view(hosts.findByUserId(userId).orElseThrow(HostOnboardingService::notStarted));
    }

    @Transactional
    HostOnboardingResponse updateProfile(long userId, HostProfileRequest request) {
        HostProfile host = lock(userId);
        String displayName = request.displayName().trim();
        String bio = blankToNull(request.bio());
        if (host.getStatus() == HostStatus.VERIFIED) {
            if (request.hostType() != host.getHostType()) {
                throw new ApiException(ErrorCode.HOST_ONBOARDING_LOCKED,
                        "The host type of a verified host cannot be changed. Please contact support.");
            }
            host.updateDisplay(displayName, bio);
        } else {
            requireEditable(host);
            host.updateProfile(request.hostType(), displayName, bio);
        }
        return save(host);
    }

    @Transactional
    HostOnboardingResponse updateBusinessDetails(long userId, BusinessDetailsRequest request) {
        HostProfile host = lock(userId);
        requireEditable(host);
        if (addresses.findLiveAddress(userId, request.addressId()).isEmpty()) {
            throw ApiException.invalidField("addressId", "NOT_FOUND", "Choose one of your saved addresses.");
        }
        String legalName = blankToNull(request.legalName());
        String gstin = blankToNull(request.gstin());
        if (host.getHostType() == HostType.BUSINESS) {
            if (legalName == null) {
                throw ApiException.invalidField("legalName", "REQUIRED", "Enter the registered business name.");
            }
            if (gstin != null) {
                gstin = gstin.toUpperCase(Locale.ROOT);
                if (!GSTIN.matcher(gstin).matches()) {
                    throw ApiException.invalidField("gstin", "INVALID_GSTIN", "Enter a valid 15-character GSTIN.");
                }
            }
        } else if (legalName != null || gstin != null) {
            String field = legalName != null ? "legalName" : "gstin";
            throw ApiException.invalidField(field, "NOT_ALLOWED", "Only business hosts have business details.");
        }
        host.updateBusinessDetails(legalName, gstin, request.addressId());
        return save(host);
    }

    @Transactional
    HostOnboardingResponse uploadDocument(long userId, DocumentType documentType, String documentLast4,
                                          byte[] content) {
        HostProfile host = lock(userId);
        requireEditable(host);
        if (documentType == null) {
            throw ApiException.invalidField("documentType", "REQUIRED", "Choose the document type.");
        }
        VerificationType type = documentType.verificationType();
        if (type == VerificationType.BUSINESS_REGISTRATION && host.getHostType() != HostType.BUSINESS) {
            throw ApiException.invalidField("documentType", "NOT_ALLOWED",
                    "Business documents are only needed for business hosts.");
        }
        String last4 = documentLast4 == null ? "" : documentLast4.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
        if (!LAST4.matcher(last4).matches()) {
            throw ApiException.invalidField("documentLast4", "INVALID_LAST4",
                    "Enter only the last 4 letters or digits of the document number.");
        }
        VerificationDocuments.Stored stored = documents.store(host.getId(), content);
        Instant now = now();
        HostVerification row = verifications
                .findFirstByHostProfileIdAndTypeAndStatusOrderByIdDesc(host.getId(), type, VerificationStatus.PENDING)
                .orElseGet(() -> new HostVerification(host.getId(), type, now));
        documents.deleteAfterCommit(row.getDocumentStorageKey());
        row.attachDocument(documentType, last4, stored.key(), stored.contentType(), now);
        verifications.save(row);
        return save(host);
    }

    @Transactional
    HostOnboardingResponse updatePayout(long userId, PayoutDetailsRequest request) {
        HostProfile host = lock(userId);
        if (host.getStatus() == HostStatus.VERIFIED) {
            throw new ApiException(ErrorCode.HOST_ONBOARDING_LOCKED,
                    "Payout details of a verified host cannot be changed online yet. Please contact support.");
        }
        requireEditable(host);
        String number = request.accountNumber().replaceAll("[\\s-]", "");
        if (!ACCOUNT_NUMBER.matcher(number).matches()) {
            throw ApiException.invalidField("accountNumber", "INVALID_ACCOUNT_NUMBER",
                    "Enter a bank account number of 9 to 18 digits.");
        }
        String ifsc = request.ifsc().trim().toUpperCase(Locale.ROOT);
        if (!IFSC.matcher(ifsc).matches()) {
            throw ApiException.invalidField("ifsc", "INVALID_IFSC", "Enter a valid 11-character IFSC.");
        }
        byte[] encrypted = cipher.encrypt(number.getBytes(StandardCharsets.US_ASCII), payoutContext(host));
        host.updatePayout(request.accountHolderName().trim(), request.bankName().trim(), encrypted,
                number.substring(number.length() - 4), ifsc);
        return save(host);
    }

    @Transactional
    HostOnboardingResponse acceptAgreement(long userId, AgreementRequest request, String ipAddress) {
        HostProfile host = lock(userId);
        if (host.getStatus() != HostStatus.VERIFIED) {
            requireEditable(host);
        }
        if (!properties.agreementVersion().equals(request.version().trim())) {
            throw ApiException.invalidField("version", "AGREEMENT_VERSION_OUTDATED",
                    "Accept the current Host Agreement version " + properties.agreementVersion() + ".");
        }
        recordAgreement(host, ipAddress);
        return save(host);
    }

    @Transactional
    HostOnboardingResponse submit(long userId) {
        HostProfile host = lock(userId);
        if (host.getStatus() == HostStatus.SUSPENDED) {
            throw new ApiException(ErrorCode.HOST_CAPABILITY_SUSPENDED);
        }
        if (!host.getStatus().editable()) {
            throw new ApiException(ErrorCode.HOST_STATUS_CONFLICT,
                    "This application has already been submitted (status " + host.getStatus() + ").");
        }
        if (profiles.phoneOf(userId).isEmpty()) {
            throw new ApiException(ErrorCode.PHONE_REQUIRED);
        }
        List<OnboardingStep> missing = views.missingBeforeSubmit(host);
        if (!missing.isEmpty()) {
            throw new ApiException(ErrorCode.HOST_ONBOARDING_INCOMPLETE,
                    ErrorCode.HOST_ONBOARDING_INCOMPLETE.defaultMessage(), Map.of("missingSteps", missing));
        }
        Instant now = now();
        HostVerification bank = verifications
                .findFirstByHostProfileIdAndTypeAndStatusOrderByIdDesc(host.getId(), VerificationType.BANK_ACCOUNT,
                        VerificationStatus.PENDING)
                .orElseGet(() -> new HostVerification(host.getId(), VerificationType.BANK_ACCOUNT, now));
        bank.describeBankAccount(host.getPayoutAccountLast4(), now);
        verifications.save(bank);
        host.submit(now);
        return save(host);
    }

    /** Records the current Host Agreement version on the host and in terms_acceptances (with IP). */
    void recordAgreement(HostProfile host, String ipAddress) {
        Instant now = now();
        host.acceptAgreement(properties.agreementVersion(), now);
        jdbc.update("""
                INSERT INTO terms_acceptances (user_id, document_type, document_version, accepted_at, ip_address)
                VALUES (?, 'HOST_AGREEMENT', ?, ?, ?)
                ON DUPLICATE KEY UPDATE id = id""",
                host.getUserId(), properties.agreementVersion(), java.sql.Timestamp.from(now), ipAddress);
    }

    static String payoutContext(HostProfile host) {
        return "host_profiles.payout_account:" + host.getId();
    }

    private HostProfile lock(long userId) {
        return hosts.lockByUserId(userId).orElseThrow(HostOnboardingService::notStarted);
    }

    private HostOnboardingResponse save(HostProfile host) {
        HostProfile saved = hosts.saveAndFlush(host);
        entityManager.refresh(saved); // updated_at is set by MySQL
        return views.view(saved);
    }

    private static void requireEditable(HostProfile host) {
        switch (host.getStatus()) {
            case DRAFT, REJECTED -> { }
            case SUSPENDED -> throw new ApiException(ErrorCode.HOST_CAPABILITY_SUSPENDED);
            case VERIFIED -> throw new ApiException(ErrorCode.HOST_ONBOARDING_LOCKED,
                    "Verified host details cannot be changed online yet. Please contact support.");
            default -> throw new ApiException(ErrorCode.HOST_ONBOARDING_LOCKED,
                    "Your application is being reviewed; details cannot be changed until a decision is made.");
        }
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static ApiException notStarted() {
        return new ApiException(ErrorCode.NOT_FOUND,
                "Host onboarding has not been started. Use POST /api/v1/users/me/host-capability first.");
    }
}
