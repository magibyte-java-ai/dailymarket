package com.dailymarket.platform.events;

import java.time.Instant;
import java.util.Map;

/**
 * admin.action: every staff change is published by the service that made it and stored by dm-audit-app-service.
 * {@code action} is e.g. "product.update", {@code entityType} "product", {@code entityId} the public id or code.
 */
public record AdminActionEvent(
        String service, String action, String entityType, String entityId, Long actorUserId, String actorName,
        String summary, Map<String, Object> details, String ipAddress, String requestId, Instant occurredAt) {}
