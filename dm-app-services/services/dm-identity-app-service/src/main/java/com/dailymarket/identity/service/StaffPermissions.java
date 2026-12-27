package com.dailymarket.identity.service;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The permissions a staff token carries ({@code perms} claim and the session's {@code user.permissions}).
 *
 * <p>Roles are edited with the prototype's six permissions (orders, catalog, marketing, customers, reports, settings).
 * Some back-office endpoints check finer keys, which the permission covering them grants (the web app's
 * {@code expandPermissions}): catalog &rarr; products + inventory, customers &rarr; reviews, settings &rarr; content.
 * The locked Owner role also gets {@code "*"}.
 */
public final class StaffPermissions {

    public static final String ALL = "*";

    static final Map<String, List<String>> ALIASES = Map.of(
            "catalog", List.of("products", "inventory"),
            "customers", List.of("reviews"),
            "settings", List.of("content"));

    private StaffPermissions() {}

    public static List<String> expand(List<String> roleCodes, boolean owner) {
        Set<String> out = new LinkedHashSet<>();
        if (owner) out.add(ALL);
        for (String code : roleCodes) {
            String c = code.toLowerCase();
            out.add(c);
            out.addAll(ALIASES.getOrDefault(c, List.of()));
        }
        return List.copyOf(out);
    }
}
