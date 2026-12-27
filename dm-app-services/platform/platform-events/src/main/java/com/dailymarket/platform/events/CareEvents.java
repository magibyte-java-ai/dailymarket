package com.dailymarket.platform.events;

import java.math.BigDecimal;
import java.time.Instant;

/** Published by dm-care-app-service. Keyed by claim id. */
public final class CareEvents {
    private CareEvents() {}

    /** claim.opened */
    public record ClaimOpenedEvent(Long claimId, String claimNumber, Long orderId, Long customerId, Instant occurredAt) {}

    /** claim.resolved. decision: approve, partial, reject. settlement: wallet, original, replacement, none. */
    public record ClaimResolvedEvent(
            Long claimId, String claimNumber, Long orderId, Long customerId, String decision, BigDecimal amount,
            String settlement, String noteToCustomer, Instant occurredAt) {}
}
