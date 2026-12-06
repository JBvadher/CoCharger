package com.evshare.auth;

import java.time.Instant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface AuthSessionRepository extends JpaRepository<AuthSession, Long> {

    @Query("select count(s) > 0 from AuthSession s where s.id = :id and s.userId = :userId and s.revokedAt is null")
    boolean isActive(@Param("id") long id, @Param("userId") long userId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update AuthSession s set s.revokedAt = :now, s.revokeReason = :reason
             where s.userId = :userId and s.revokedAt is null and s.id <> :exceptId""")
    int revokeAllForUserExcept(@Param("userId") long userId, @Param("exceptId") long exceptId,
                               @Param("reason") AuthSession.RevokeReason reason, @Param("now") Instant now);

    /** Sessions that ended (revoked, or idle past the refresh lifetime) before {@code cutoff}. */
    @Modifying
    @Query("""
            delete from AuthSession s
             where (s.revokedAt is not null and s.revokedAt < :cutoff) or s.lastUsedAt < :cutoff""")
    int deleteEndedBefore(@Param("cutoff") Instant cutoff);
}
