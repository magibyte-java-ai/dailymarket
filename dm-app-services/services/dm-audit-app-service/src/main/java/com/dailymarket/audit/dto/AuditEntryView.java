package com.dailymarket.audit.dto;

import java.time.OffsetDateTime;
import java.util.Map;
import lombok.Builder;

/**
 * An audit-log row as the admin table shows it. The spec's fields are {@code id, at, staff, action, detail};
 * {@code action} is the human summary ("Refund RM5.00 on DM-888805"), {@code detail} the detail values
 * ("wallet · Goodwill"), {@code actionCode} the machine code ("order.refund") when the producer sent one.
 */
@Builder
public record AuditEntryView(
        String id,
        OffsetDateTime at,
        String staff,
        String staffId,
        String actorType,
        String service,
        String action,
        String actionCode,
        String entityType,
        String entityId,
        String detail,
        Map<String, Object> details,
        String traceId) {}
