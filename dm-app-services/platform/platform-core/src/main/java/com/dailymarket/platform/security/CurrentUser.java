package com.dailymarket.platform.security;

import com.dailymarket.platform.error.ApiException;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * The caller, taken from the access token. Add a {@code CurrentUser user} parameter to any controller method;
 * for guests ("shopper" endpoints) it is {@link #anonymous()}.
 *
 * <p>Token claims (issued by dm-identity-app-service): {@code sub} = users.id (also the customer id, because
 * customer_profiles.id = users.id), {@code uid} = users.public_id, {@code name}, {@code roles} = ["CUSTOMER"] or
 * ["ADMIN"], {@code perms} = staff permission codes (e.g. "orders.write").
 */
public record CurrentUser(Long userId, UUID publicId, String name, Set<String> roles, Set<String> permissions) {

    private static final CurrentUser ANONYMOUS = new CurrentUser(null, null, null, Set.of(), Set.of());

    public static CurrentUser anonymous() {
        return ANONYMOUS;
    }

    public static CurrentUser from(Jwt jwt) {
        String uid = jwt.getClaimAsString(Claims.PUBLIC_ID);
        return new CurrentUser(
                Long.valueOf(jwt.getSubject()),
                uid == null ? null : UUID.fromString(uid),
                jwt.getClaimAsString(Claims.NAME),
                Set.copyOf(jwt.getClaimAsStringList(Claims.ROLES) == null ? java.util.List.of() : jwt.getClaimAsStringList(Claims.ROLES)),
                Set.copyOf(jwt.getClaimAsStringList(Claims.PERMISSIONS) == null ? java.util.List.of() : jwt.getClaimAsStringList(Claims.PERMISSIONS)));
    }

    /** The caller of the current request (anonymous when there is no valid token). */
    public static CurrentUser current() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken token) {
            return from(token.getToken());
        }
        return ANONYMOUS;
    }

    public boolean isAuthenticated() {
        return userId != null;
    }

    public boolean isAdmin() {
        return roles.contains(Roles.ADMIN);
    }

    public boolean isCustomer() {
        return roles.contains(Roles.CUSTOMER);
    }

    public boolean can(String permission) {
        return isAdmin() && (permissions.isEmpty() || permissions.contains(permission) || permissions.contains("*"));
    }

    /** The logged-in user's id, or 401. */
    public Long requireUserId() {
        if (userId == null) throw ApiException.unauthenticated("Please log in to continue");
        return userId;
    }

    /** customer_profiles.id equals users.id. */
    public Long requireCustomerId() {
        return requireUserId();
    }

    public String displayName() {
        return name == null ? (userId == null ? "guest" : "user " + userId) : name;
    }

    public static final class Claims {
        public static final String PUBLIC_ID = "uid";
        public static final String NAME = "name";
        public static final String ROLES = "roles";
        public static final String PERMISSIONS = "perms";

        private Claims() {}
    }
}
