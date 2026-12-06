package com.evshare.auth;

/**
 * Result of login, refresh and password change. The access token is for the
 * {@code Authorization: Bearer} header and must be kept in memory only; the refresh token is
 * never in the body, only in the {@code HttpOnly} cookie.
 */
public record AuthTokenResponse(String accessToken, String tokenType, long expiresIn, AccountResponse user) {

    static AuthTokenResponse of(AccessTokenService.IssuedAccessToken token, AccountResponse user) {
        return new AuthTokenResponse(token.value(), "Bearer", token.expiresInSeconds(), user);
    }
}
