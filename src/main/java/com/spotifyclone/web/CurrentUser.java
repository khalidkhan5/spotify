package com.spotifyclone.web;

import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Reads "who is calling" from the already-verified JWT. No DB lookup is needed to know
 * the caller: the user id is the token's subject ("sub" claim), set at login.
 */
public final class CurrentUser {

    private CurrentUser() {}

    public static long id(Jwt jwt) {
        return Long.parseLong(jwt.getSubject());
    }
}
