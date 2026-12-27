package com.dailymarket.platform.events;

import java.time.Instant;
import java.util.UUID;

/** Published by dm-identity-app-service. */
public final class IdentityEvents {
    private IdentityEvents() {}

    /** user.registered: a customer account was created (password, OTP or social sign-up). */
    public record UserRegisteredEvent(
            Long userId, UUID publicId, String email, String phone, String fullName, String language,
            String signupMethod, String referralCode, Instant occurredAt) {}

    /** role.updated: a staff role or its permissions changed (permission caches evict). */
    public record RoleUpdatedEvent(Long roleId, String code, boolean deleted, Instant occurredAt) {}
}
