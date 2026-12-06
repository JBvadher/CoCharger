package com.evshare.security;

import com.evshare.common.error.ErrorCode;
import com.evshare.common.error.ErrorResponseFactory;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Writes security failures in the standard error body (docs/api-conventions.md §5):
 * missing or invalid token → 401 UNAUTHENTICATED, expired token → 401 TOKEN_EXPIRED (the SPA
 * refreshes once and retries), deactivated account → 403 ACCOUNT_SUSPENDED, missing role → 403 FORBIDDEN.
 */
@Component
public class SecurityErrorHandlers {

    private final ErrorResponseFactory errors;
    private final JsonMapper json;

    public SecurityErrorHandlers(ErrorResponseFactory errors, JsonMapper json) {
        this.errors = errors;
        this.json = json;
    }

    public AuthenticationEntryPoint entryPoint() {
        return (request, response, ex) -> {
            ErrorCode code = codeFor(ex);
            if (code.status().value() == HttpServletResponse.SC_UNAUTHORIZED) {
                response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
            }
            write(response, code);
        };
    }

    public AccessDeniedHandler accessDeniedHandler() {
        return (request, response, ex) -> write(response, ErrorCode.FORBIDDEN);
    }

    static ErrorCode codeFor(AuthenticationException ex) {
        if (ex instanceof ApiAuthenticationException api) {
            return api.code();
        }
        for (Throwable t = ex; t != null; t = t.getCause()) {
            if (t instanceof JwtValidationException invalid && invalid.getErrors().stream()
                    .anyMatch(e -> e.getDescription() != null && e.getDescription().contains("expired"))) {
                return ErrorCode.TOKEN_EXPIRED;
            }
        }
        return ErrorCode.UNAUTHENTICATED;
    }

    private void write(HttpServletResponse response, ErrorCode code) throws IOException {
        response.setStatus(code.status().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        json.writeValue(response.getOutputStream(), errors.create(code));
    }
}
