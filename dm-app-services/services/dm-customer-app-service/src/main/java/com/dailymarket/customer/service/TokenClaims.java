package com.dailymarket.customer.service;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * E-mail and mobile are owned by dm-identity-app-service and are not columns of customer_profiles. When the access token
 * carries them (optional {@code email} / {@code phone} claims) the account endpoints echo them; otherwise null.
 */
final class TokenClaims {
    private TokenClaims() {}

    static String email() {
        return claim("email");
    }

    static String phone() {
        String p = claim("phone");
        return p != null ? p : claim("phone_number");
    }

    private static String claim(String name) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken t) {
            Object v = t.getToken().getClaims().get(name);
            return v == null ? null : v.toString();
        }
        return null;
    }
}
