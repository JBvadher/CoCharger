package com.evshare.user;

import com.evshare.common.error.ApiException;
import com.evshare.common.error.ErrorCode;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Public API of the user module for account identity, roles and status. Other modules
 * (auth, later admin/host) use this service, never the repositories.
 */
@Service
public class UserAccountService {

    private final UserRepository users;
    private final RoleRepository roles;
    private final UserRoleRepository userRoles;
    private final UserProfileRepository profiles;

    UserAccountService(UserRepository users, RoleRepository roles, UserRoleRepository userRoles,
                       UserProfileRepository profiles) {
        this.users = users;
        this.roles = roles;
        this.userRoles = userRoles;
        this.profiles = profiles;
    }

    /** Emails are compared case-insensitively and stored trimmed and lowercase (BR-ACC-01). */
    public static String normalizeEmail(String email) {
        return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }

    @Transactional(readOnly = true)
    public Optional<User> findByEmail(String email) {
        return users.findByEmail(normalizeEmail(email));
    }

    @Transactional(readOnly = true)
    public Optional<User> findById(long id) {
        return users.findById(id);
    }

    /**
     * Locks the {@code users} row until the caller's transaction ends, so actions of one user that
     * depend on a count (e.g. booking limits) run one at a time.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void lock(long userId) {
        users.lockRow(userId);
    }

    /**
     * Creates a {@code PENDING_VERIFICATION} account with its profile row and the DRIVER role
     * (FR-AUTH-01, BR-ACC-04). Must run inside the caller's transaction.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public User createAccount(String email, String passwordHash, String fullName) {
        String normalized = normalizeEmail(email);
        if (users.existsByEmail(normalized)) {
            throw new ApiException(ErrorCode.EMAIL_ALREADY_REGISTERED);
        }
        User user;
        try {
            user = users.saveAndFlush(new User(normalized, passwordHash));
        } catch (DataIntegrityViolationException e) {
            // Two registrations for the same email at the same moment: uk_users_email decides.
            throw new ApiException(ErrorCode.EMAIL_ALREADY_REGISTERED);
        }
        profiles.save(new UserProfile(user.getId(), fullName.trim()));
        grantRole(user.getId(), RoleCode.DRIVER, null);
        return user;
    }

    @Transactional(readOnly = true)
    public Set<RoleCode> rolesOf(long userId) {
        Set<RoleCode> result = EnumSet.noneOf(RoleCode.class);
        result.addAll(userRoles.findRoleCodes(userId));
        return result;
    }

    /** Adds a role if the user does not hold it yet. {@code grantedBy} null = system. */
    @Transactional
    public void grantRole(long userId, RoleCode code, Long grantedBy) {
        Role role = roles.findByCode(code)
                .orElseThrow(() -> new IllegalStateException("Role missing from reference data: " + code));
        UserRole.Key key = new UserRole.Key(userId, role.getId());
        if (!userRoles.existsById(key)) {
            userRoles.save(new UserRole(userId, role.getId(), grantedBy));
        }
    }

    @Transactional(readOnly = true)
    public boolean anyUserHasRole(RoleCode code) {
        return userRoles.countByRole(code) > 0;
    }

    /** Number of ACTIVE users holding {@code code}, not counting {@code excludedUserId}. */
    @Transactional(readOnly = true)
    public long countActiveWithRoleExcluding(RoleCode code, long excludedUserId) {
        return userRoles.countUsersWithRoleAndStatusExcluding(code, UserStatus.ACTIVE, excludedUserId);
    }

    /**
     * Counts a wrong password and locks login when {@code threshold} consecutive failures are
     * reached. Returns true if this attempt caused the lock.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean recordFailedLogin(long userId, int threshold, Instant lockUntil) {
        users.incrementFailedLogins(userId);
        return users.lockIfThresholdReached(userId, threshold, lockUntil) > 0;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void recordSuccessfulLogin(long userId, Instant now) {
        users.recordSuccessfulLogin(userId, now);
    }

    /** Re-hashes a password stored with a weaker BCrypt cost (e.g. the dev seed's cost 10). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void upgradePasswordHash(long userId, String newHash) {
        users.upgradePasswordHash(userId, newHash);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void clearLoginLock(long userId) {
        users.clearLoginLock(userId);
    }

    /** SUSPENDED and access tokens revoked. Caller checks permissions and BR-ACC-09. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void suspend(User user) {
        user.suspend();
    }

    /** Back to ACTIVE, or PENDING_VERIFICATION if the email was never verified. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void reactivate(User user) {
        user.reactivate();
    }
}
