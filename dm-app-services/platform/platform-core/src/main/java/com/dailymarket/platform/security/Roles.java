package com.dailymarket.platform.security;

/**
 * Role names in the token's {@code roles} claim. Spring sees them as authorities ROLE_ADMIN / ROLE_CUSTOMER:
 *
 * <pre>
 * &#64;PreAuthorize(Roles.IS_ADMIN)        // staff
 * &#64;PreAuthorize(Roles.IS_CUSTOMER)     // logged-in shopper
 * &#64;PreAuthorize("hasRole('ADMIN') and hasAuthority('orders.write')")   // fine-grained staff permission
 * </pre>
 */
public final class Roles {
    private Roles() {}

    public static final String ADMIN = "ADMIN";
    public static final String CUSTOMER = "CUSTOMER";

    public static final String IS_ADMIN = "hasRole('ADMIN')";
    public static final String IS_CUSTOMER = "hasRole('CUSTOMER')";
    public static final String IS_AUTHENTICATED = "isAuthenticated()";
}
