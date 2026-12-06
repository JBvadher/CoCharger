package com.evshare.host;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.evshare.address.AddressDirectory;
import com.evshare.address.AddressResponse;
import com.evshare.common.crypto.DataCipher;
import com.evshare.common.crypto.EncryptionProperties;
import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import com.evshare.user.ProfileService;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

class HostOnboardingServiceTest {

    static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");
    static final String VERSION = "2026-12-01";

    final HostProfileRepository hosts = mock(HostProfileRepository.class);
    final HostVerificationRepository verifications = mock(HostVerificationRepository.class);
    final AddressDirectory addresses = mock(AddressDirectory.class);
    final ProfileService profiles = mock(ProfileService.class);
    final VerificationDocuments documents = mock(VerificationDocuments.class);
    final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    final DataCipher cipher = new DataCipher(new EncryptionProperties(null, true));
    final HostProperties properties = new HostProperties(VERSION, 5_242_880);
    final HostViews views = new HostViews(verifications, addresses, properties);
    final HostOnboardingService service = new HostOnboardingService(hosts, verifications, views, documents,
            addresses, profiles, cipher, properties, jdbc, mock(EntityManager.class), Clock.fixed(NOW, ZoneOffset.UTC));
    final List<HostVerification> rows = new ArrayList<>();

    HostProfile host;

    @BeforeEach
    void setUp() {
        host = new HostProfile(1, HostType.INDIVIDUAL, "Asha", null);
        ReflectionTestUtils.setField(host, "id", 10L);
        when(hosts.lockByUserId(1)).thenReturn(Optional.of(host));
        when(hosts.findByUserId(1)).thenReturn(Optional.of(host));
        when(hosts.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        when(verifications.findByHostProfileIdOrderByIdAsc(10)).thenReturn(rows);
        when(verifications.save(any())).thenAnswer(inv -> {
            HostVerification v = inv.getArgument(0);
            if (!rows.contains(v)) {
                ReflectionTestUtils.setField(v, "id", 100L + rows.size());
                rows.add(v);
            }
            return v;
        });
        when(addresses.findLiveAddress(eq(1L), anyLong())).thenReturn(Optional.empty());
        when(addresses.findLiveAddress(1, 5)).thenReturn(Optional.of(address()));
        when(profiles.phoneOf(1)).thenReturn(Optional.of("+919876543210"));
        when(documents.store(eq(10L), any())).thenAnswer(inv -> new VerificationDocuments.Stored(
                "private/host-verifications/10/" + java.util.UUID.randomUUID() + ".bin", "application/pdf"));
    }

    @Test
    void newHostStartsWithOnlyTheProfileStepComplete() {
        HostOnboardingResponse view = service.get(1);
        assertThat(view.status()).isEqualTo(HostStatus.DRAFT);
        assertThat(view.progress().steps()).extracting(HostOnboardingResponse.Step::step).containsExactly(
                OnboardingStep.HOST_PROFILE, OnboardingStep.BUSINESS_DETAILS, OnboardingStep.IDENTITY_DOCUMENT,
                OnboardingStep.PAYOUT_DETAILS, OnboardingStep.HOST_AGREEMENT, OnboardingStep.SUBMISSION,
                OnboardingStep.VERIFICATION);
        assertThat(view.progress().completedSteps()).isEqualTo(1);
        assertThat(view.progress().nextStep()).isEqualTo(OnboardingStep.BUSINESS_DETAILS);
        assertThat(view.progress().canSubmit()).isFalse();
        assertThat(view.agreement().currentVersion()).isEqualTo(VERSION);
        assertThat(view.payout()).isNull();
    }

    @Test
    void completingEveryStepAllowsSubmission() {
        completeIndividualOnboarding();
        HostOnboardingResponse ready = service.get(1);
        assertThat(ready.progress().canSubmit()).isTrue();
        assertThat(ready.progress().nextStep()).isEqualTo(OnboardingStep.SUBMISSION);

        HostOnboardingResponse submitted = service.submit(1);
        assertThat(submitted.status()).isEqualTo(HostStatus.SUBMITTED);
        assertThat(submitted.submittedAt()).isEqualTo(NOW);
        assertThat(submitted.progress().nextStep()).isEqualTo(OnboardingStep.VERIFICATION);
        assertThat(rows).extracting(HostVerification::getType)
                .containsExactly(VerificationType.IDENTITY, VerificationType.BANK_ACCOUNT);
        assertThat(rows.get(1).getDocumentLast4()).isEqualTo("6789");

        assertThatThrownBy(() -> service.submit(1)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.code()).isEqualTo(ErrorCode.HOST_STATUS_CONFLICT));
        assertThatThrownBy(() -> service.updatePayout(1, payout("123456789"))).isInstanceOfSatisfying(
                ApiException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.HOST_ONBOARDING_LOCKED));
    }

    @Test
    void submittingAnIncompleteApplicationListsTheMissingSteps() {
        assertThatThrownBy(() -> service.submit(1)).isInstanceOfSatisfying(ApiException.class, e -> {
            assertThat(e.code()).isEqualTo(ErrorCode.HOST_ONBOARDING_INCOMPLETE);
            assertThat(e.details().get("missingSteps")).isEqualTo(List.of(OnboardingStep.BUSINESS_DETAILS,
                    OnboardingStep.IDENTITY_DOCUMENT, OnboardingStep.PAYOUT_DETAILS, OnboardingStep.HOST_AGREEMENT));
        });
    }

    @Test
    void businessHostsNeedALegalNameAndABusinessDocument() {
        service.updateProfile(1, new HostProfileRequest(HostType.BUSINESS, "Asha EV", null));
        assertThatThrownBy(() -> service.updateBusinessDetails(1, new BusinessDetailsRequest(5L, " ", null)))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.fieldErrors().get(0).field()).isEqualTo("legalName"));
        assertThatThrownBy(() -> service.updateBusinessDetails(1,
                new BusinessDetailsRequest(5L, "Asha EV Pvt Ltd", "29ABCDE1234F1Z")))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.fieldErrors().get(0).code()).isEqualTo("INVALID_GSTIN"));
        HostOnboardingResponse view = service.updateBusinessDetails(1,
                new BusinessDetailsRequest(5L, "Asha EV Pvt Ltd", "29abcde1234f1z5"));
        assertThat(view.business().gstin()).isEqualTo("29ABCDE1234F1Z5");
        assertThat(view.progress().steps()).extracting(HostOnboardingResponse.Step::step)
                .contains(OnboardingStep.BUSINESS_DOCUMENT);

        service.uploadDocument(1, DocumentType.GST_CERTIFICATE, "1Z55", new byte[] {1});
    }

    @Test
    void individualHostsCannotGiveBusinessDetailsOrDocuments() {
        assertThatThrownBy(() -> service.updateBusinessDetails(1, new BusinessDetailsRequest(5L, "Shop", null)))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.fieldErrors().get(0).code()).isEqualTo("NOT_ALLOWED"));
        assertThatThrownBy(() -> service.uploadDocument(1, DocumentType.GST_CERTIFICATE, "1Z55", new byte[] {1}))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.fieldErrors().get(0).code()).isEqualTo("NOT_ALLOWED"));
        verify(documents, never()).store(anyLong(), any());
    }

    @Test
    void addressMustBeOneOfTheHostsOwnAddresses() {
        assertThatThrownBy(() -> service.updateBusinessDetails(1, new BusinessDetailsRequest(99L, null, null)))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.fieldErrors().get(0).field()).isEqualTo("addressId"));
    }

    @Test
    void onlyTheLastFourCharactersOfADocumentNumberAreAccepted() {
        for (String bad : new String[] {"123", "12345", "ab#1", null}) {
            assertThatThrownBy(() -> service.uploadDocument(1, DocumentType.PAN, bad, new byte[] {1}))
                    .as(String.valueOf(bad)).isInstanceOfSatisfying(ApiException.class,
                            e -> assertThat(e.fieldErrors().get(0).code()).isEqualTo("INVALID_LAST4"));
        }
        HostOnboardingResponse view = service.uploadDocument(1, DocumentType.PAN, " 34-5f ", new byte[] {1});
        assertThat(view.verifications()).singleElement().satisfies(v -> {
            assertThat(v.type()).isEqualTo(VerificationType.IDENTITY);
            assertThat(v.documentType()).isEqualTo(DocumentType.PAN);
            assertThat(v.last4()).isEqualTo("345F");
            assertThat(v.documentOnFile()).isTrue();
        });
    }

    @Test
    void replacingAPendingDocumentDeletesTheOldFile() {
        service.uploadDocument(1, DocumentType.PAN, "1234", new byte[] {1});
        String first = rows.get(0).getDocumentStorageKey();
        when(verifications.findFirstByHostProfileIdAndTypeAndStatusOrderByIdDesc(10, VerificationType.IDENTITY,
                VerificationStatus.PENDING)).thenReturn(Optional.of(rows.get(0)));
        service.uploadDocument(1, DocumentType.PASSPORT, "Z123", new byte[] {1});
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).getDocumentType()).isEqualTo(DocumentType.PASSPORT);
        verify(documents).deleteAfterCommit(first);
    }

    @Test
    void payoutAccountNumberIsEncryptedAndOnlyTheLastFourDigitsAreShown() {
        assertThatThrownBy(() -> service.updatePayout(1, payout("12345"))).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.fieldErrors().get(0).code()).isEqualTo("INVALID_ACCOUNT_NUMBER"));
        assertThatThrownBy(() -> service.updatePayout(1, new PayoutDetailsRequest("Asha", "HDFC Bank",
                "123456789", "HDFC1234567"))).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.fieldErrors().get(0).code()).isEqualTo("INVALID_IFSC"));

        HostOnboardingResponse view = service.updatePayout(1, payout("1234 5678 9012"));
        assertThat(view.payout().accountNumberMasked()).isEqualTo("XXXXXX9012");
        assertThat(view.payout().ifsc()).isEqualTo("HDFC0001234");
        byte[] stored = (byte[]) ReflectionTestUtils.getField(host, "payoutAccountNumberEnc");
        assertThat(new String(stored, StandardCharsets.ISO_8859_1)).doesNotContain("123456789012");
        assertThat(cipher.decrypt(stored, HostOnboardingService.payoutContext(host)))
                .isEqualTo("123456789012".getBytes(StandardCharsets.US_ASCII));
        assertThat(payout("1").toString()).doesNotContain("accountNumber=1");
    }

    @Test
    void agreementMustBeTheCurrentVersionAndIsRecorded() {
        assertThatThrownBy(() -> service.acceptAgreement(1, new AgreementRequest("2025-01-01", true), "1.2.3.4"))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.fieldErrors().get(0).code()).isEqualTo("AGREEMENT_VERSION_OUTDATED"));
        HostOnboardingResponse view = service.acceptAgreement(1, new AgreementRequest(VERSION, true), "1.2.3.4");
        assertThat(view.agreement().acceptedVersion()).isEqualTo(VERSION);
        assertThat(view.agreement().upToDate()).isTrue();
        verify(jdbc).update(any(String.class), eq(1L), eq(VERSION), any(), eq("1.2.3.4"));
    }

    @Test
    void verifiedHostsMayOnlyChangeNameAndBio() {
        host.approve(99, NOW);
        HostOnboardingResponse view = service.updateProfile(1,
                new HostProfileRequest(HostType.INDIVIDUAL, " New name ", " New bio "));
        assertThat(view.displayName()).isEqualTo("New name");
        assertThat(view.bio()).isEqualTo("New bio");
        assertThatThrownBy(() -> service.updateProfile(1, new HostProfileRequest(HostType.BUSINESS, "X", null)))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.HOST_ONBOARDING_LOCKED));
        assertThatThrownBy(() -> service.uploadDocument(1, DocumentType.PAN, "1234", new byte[] {1}))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.HOST_ONBOARDING_LOCKED));
    }

    @Test
    void suspendedHostsCannotChangeAnything() {
        host.approve(99, NOW);
        host.suspend("Fraud check", NOW);
        assertThatThrownBy(() -> service.updateProfile(1, new HostProfileRequest(HostType.INDIVIDUAL, "X", null)))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.HOST_CAPABILITY_SUSPENDED));
        assertThatThrownBy(() -> service.submit(1)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.code()).isEqualTo(ErrorCode.HOST_CAPABILITY_SUSPENDED));
    }

    @Test
    void onboardingMustBeStartedFirst() {
        when(hosts.findByUserId(2)).thenReturn(Optional.empty());
        when(hosts.lockByUserId(2)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.get(2)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.code()).isEqualTo(ErrorCode.NOT_FOUND));
        assertThatThrownBy(() -> service.submit(2)).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.code()).isEqualTo(ErrorCode.NOT_FOUND));
    }

    private void completeIndividualOnboarding() {
        service.updateBusinessDetails(1, new BusinessDetailsRequest(5L, null, null));
        service.uploadDocument(1, DocumentType.AADHAAR, "4321", new byte[] {1});
        service.updatePayout(1, payout("123456789"));
        service.acceptAgreement(1, new AgreementRequest(VERSION, true), null);
    }

    private static PayoutDetailsRequest payout(String number) {
        return new PayoutDetailsRequest("Asha Rao", "HDFC Bank", number, "hdfc0001234");
    }

    private static AddressResponse address() {
        return new AddressResponse(5, com.evshare.address.AddressType.HOME, "Home", "12 MG Road", null, null,
                "Indiranagar", "Bengaluru", "Karnataka", "560038", "IN", null, null, NOW, NOW);
    }
}
