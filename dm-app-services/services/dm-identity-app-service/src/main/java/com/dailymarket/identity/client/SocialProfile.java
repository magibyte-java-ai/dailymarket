package com.dailymarket.identity.client;

/** What an identity provider vouches for. {@code email} is only trusted when {@code emailVerified}. */
public record SocialProfile(String provider, String subject, String email, boolean emailVerified, String name) {

    public String verifiedEmail() {
        return emailVerified && email != null && !email.isBlank() ? email.trim() : null;
    }
}
