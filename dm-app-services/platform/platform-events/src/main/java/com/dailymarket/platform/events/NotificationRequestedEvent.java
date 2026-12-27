package com.dailymarket.platform.events;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * notification.requested: any service asks dm-notification-app-service to message a customer.
 * {@code templateCode} matches notification_templates.code; {@code dedupeKey} makes retries safe
 * (e.g. "order.packed:DM-888801"). Empty {@code channels} = use the customer's preferences.
 */
public record NotificationRequestedEvent(
        Long customerId, String templateCode, Map<String, String> params, List<String> channels,
        String dedupeKey, Instant occurredAt) {}
