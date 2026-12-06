package com.evshare.user;

import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    /** Atomic increment, so parallel wrong-password attempts are all counted. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update User u set u.failedLoginCount = u.failedLoginCount + 1 where u.id = :id")
    void incrementFailedLogins(@Param("id") long id);

    /** Locks login and restarts the counter once the threshold is reached (BR-ACC-06). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update User u set u.loginLockedUntil = :until, u.failedLoginCount = 0
             where u.id = :id and u.failedLoginCount >= :threshold""")
    int lockIfThresholdReached(@Param("id") long id, @Param("threshold") int threshold,
                               @Param("until") Instant until);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update User u set u.failedLoginCount = 0, u.loginLockedUntil = null, u.lastLoginAt = :now
             where u.id = :id""")
    void recordSuccessfulLogin(@Param("id") long id, @Param("now") Instant now);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update User u set u.passwordHash = :hash where u.id = :id")
    void upgradePasswordHash(@Param("id") long id, @Param("hash") String hash);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update User u set u.failedLoginCount = 0, u.loginLockedUntil = null where u.id = :id")
    void clearLoginLock(@Param("id") long id);
}
