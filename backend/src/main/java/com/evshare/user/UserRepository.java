package com.evshare.user;

import java.time.Instant;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    @Query(value = "SELECT id FROM users WHERE id = :id FOR UPDATE", nativeQuery = true)
    Long lockRow(@Param("id") long id);

    /**
     * Admin user search. {@code pattern} is a lower-case LIKE pattern (wildcards escaped with a
     * backslash) matched against the email and the profile name; null filters are ignored.
     */
    @Query(value = """
            select u from User u
             where (:status is null or u.status = :status)
               and (:pattern is null or u.email like :pattern escape '\\'
                    or exists (select p.userId from UserProfile p
                                where p.userId = u.id and lower(p.fullName) like :pattern escape '\\'))
               and (:role is null or exists (select ur.id.userId from UserRole ur join Role r on r.id = ur.id.roleId
                                              where ur.id.userId = u.id and r.code = :role))""")
    Page<User> search(@Param("pattern") String pattern, @Param("status") UserStatus status,
                      @Param("role") RoleCode role, Pageable pageable);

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
