package com.evshare.host;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface HostVerificationRepository extends JpaRepository<HostVerification, Long> {

    List<HostVerification> findByHostProfileIdOrderByIdAsc(long hostProfileId);

    List<HostVerification> findByHostProfileIdAndStatus(long hostProfileId, VerificationStatus status);

    Optional<HostVerification> findFirstByHostProfileIdAndTypeAndStatusOrderByIdDesc(
            long hostProfileId, VerificationType type, VerificationStatus status);

    Optional<HostVerification> findByIdAndHostProfileId(long id, long hostProfileId);
}
