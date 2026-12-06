package com.evshare.host;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

interface HostProfileRepository extends JpaRepository<HostProfile, Long> {

    Optional<HostProfile> findByUserId(long userId);
}
