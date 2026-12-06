package com.evshare.security;

import java.util.Collection;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

/** Authentication whose principal is the {@link CurrentUser}; the verified JWT is the credential. */
public class CurrentUserAuthentication extends AbstractAuthenticationToken {

    private final CurrentUser principal;
    private final transient Jwt token;

    public CurrentUserAuthentication(CurrentUser principal, Jwt token,
                                     Collection<? extends GrantedAuthority> authorities) {
        super(authorities);
        this.principal = principal;
        this.token = token;
        setAuthenticated(true);
    }

    @Override
    public CurrentUser getPrincipal() {
        return principal;
    }

    @Override
    public Jwt getCredentials() {
        return token;
    }

    @Override
    public String getName() {
        return Long.toString(principal.id());
    }
}
