package com.evshare.security;

import com.evshare.common.error.ErrorCode;
import org.springframework.security.core.AuthenticationException;

/** Authentication failure that maps to a specific error code (e.g. ACCOUNT_SUSPENDED). */
public class ApiAuthenticationException extends AuthenticationException {

    private final ErrorCode code;

    public ApiAuthenticationException(ErrorCode code) {
        super(code.defaultMessage());
        this.code = code;
    }

    public ErrorCode code() {
        return code;
    }
}
