package com.evshare.auth;

import com.evshare.user.UserAccountService;
import org.springframework.context.ApplicationContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Access tokens for users that tests insert directly. */
public final class AuthTestTokens {

    private AuthTestTokens() {
    }

    public static String token(ApplicationContext context, long userId) {
        long session = new TransactionTemplate(context.getBean(PlatformTransactionManager.class)).execute(
                s -> context.getBean(AuthSessionService.class).start(userId, "127.0.0.1", "test").sessionId());
        return context.getBean(AccessTokenService.class)
                .issue(context.getBean(UserAccountService.class).findById(userId).orElseThrow(), session).value();
    }
}
