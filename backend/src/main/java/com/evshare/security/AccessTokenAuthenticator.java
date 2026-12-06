package com.evshare.security;

import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Turns a verified access token into the request's authentication (implemented by the auth
 * module, which checks the database state of the user and session and loads the roles).
 * Throw an {@code AuthenticationException} to reject the token.
 */
public interface AccessTokenAuthenticator {

    AbstractAuthenticationToken authenticate(Jwt jwt);
}
