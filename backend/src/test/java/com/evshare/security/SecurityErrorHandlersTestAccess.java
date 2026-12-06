package com.evshare.security;

import com.evshare.common.error.ErrorCode;
import org.springframework.security.core.AuthenticationException;

/** Exposes the package-private error mapping to tests in other packages. */
public final class SecurityErrorHandlersTestAccess {

    private SecurityErrorHandlersTestAccess() {
    }

    public static ErrorCode codeFor(AuthenticationException ex) {
        return SecurityErrorHandlers.codeFor(ex);
    }
}
