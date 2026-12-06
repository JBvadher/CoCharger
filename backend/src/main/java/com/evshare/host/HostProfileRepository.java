package com.evshare.host;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

interface HostProfileRepository extends JpaRepository<HostProfile, Long> {

    Optional<HostProfile> findByUserId(long userId);

    /** Row lock for onboarding changes and status transitions (host and admin cannot race). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT h FROM HostProfile h WHERE h.userId = :userId")
    Optional<HostProfile> lockByUserId(long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT h FROM HostProfile h WHERE h.id = :id")
    Optional<HostProfile> lockById(long id);

    Page<HostProfile> findByStatusIn(Collection<HostStatus> statuses, Pageable pageable);
}
