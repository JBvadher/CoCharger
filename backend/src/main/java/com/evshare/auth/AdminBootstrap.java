package com.evshare.auth;

import com.evshare.common.audit.AuditLogService;
import com.evshare.user.RoleCode;
import com.evshare.user.User;
import com.evshare.user.UserAccountService;
import com.evshare.user.UserStatus;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates the first admin (BR-ACC-09): at startup, if {@code ADMIN_BOOTSTRAP_EMAIL} is set and
 * no account holds the ADMIN role yet, the ADMIN role is granted to the registered account with
 * that email. Does nothing once any admin exists, so it cannot be used to add more admins.
 */
@Component
class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final AuthProperties properties;
    private final UserAccountService users;
    private final AuditLogService audit;

    AdminBootstrap(AuthProperties properties, UserAccountService users, AuditLogService audit) {
        this.properties = properties;
        this.users = users;
        this.audit = audit;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        String email = properties.adminBootstrapEmail();
        if (email == null || email.isBlank() || users.anyUserHasRole(RoleCode.ADMIN)) {
            return;
        }
        Optional<User> user = users.findByEmail(email)
                .filter(u -> u.getStatus() != UserStatus.DELETED && u.getStatus() != UserStatus.SUSPENDED);
        if (user.isEmpty()) {
            log.warn("ADMIN_BOOTSTRAP_EMAIL is set but no active account with that email exists yet; "
                    + "register it, then restart to grant ADMIN.");
            return;
        }
        users.grantRole(user.get().getId(), RoleCode.ADMIN, null);
        audit.record(null, "ADMIN_BOOTSTRAPPED", "USER", user.get().getId(), "ADMIN_BOOTSTRAP_EMAIL", null);
        log.info("Granted ADMIN to user {} from ADMIN_BOOTSTRAP_EMAIL", user.get().getId());
    }
}
