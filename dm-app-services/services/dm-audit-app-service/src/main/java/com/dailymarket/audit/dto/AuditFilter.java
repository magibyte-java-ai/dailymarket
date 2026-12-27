package com.dailymarket.audit.dto;

import jakarta.validation.constraints.Size;

/**
 * Filters for GET /admin/audit-log. All optional.
 *
 * @param staff      staff member id (numeric, as in the token's sub) or part of the staff name
 * @param actor      alias of {@code staff}
 * @param entityType e.g. "order", "product", "role"
 * @param entityId   exact entity id (order number, slug, public id)
 * @param action     part of the action text ("Refund", "DM-888802")
 * @param service    producing service ("catalog", "identity"…)
 * @param from       inclusive start: "2026-11-01" or an ISO-8601 instant
 * @param to         end: "2026-11-30" (whole day included) or an ISO-8601 instant (exclusive)
 * @param q          free text over summary, action, staff name and entity id
 */
public record AuditFilter(
        @Size(max = 120) String staff,
        @Size(max = 120) String actor,
        @Size(max = 60) String entityType,
        @Size(max = 200) String entityId,
        @Size(max = 120) String action,
        @Size(max = 40) String service,
        String from,
        String to,
        @Size(max = 200) String q) {

    public String actorOrStaff() {
        return staff != null && !staff.isBlank() ? staff : actor;
    }
}
