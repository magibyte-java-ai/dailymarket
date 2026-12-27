package com.dailymarket.platform.events;

import java.math.BigDecimal;
import java.time.Instant;

/** Published by dm-loyalty-app-service. Keyed by customer id. */
public final class LoyaltyEvents {
    private LoyaltyEvents() {}

    /** wallet.changed: amount is signed (credit positive). */
    public record WalletChangedEvent(Long customerId, BigDecimal amount, BigDecimal balance, String reason, Instant occurredAt) {}

    /** points.changed: points is signed. */
    public record PointsChangedEvent(Long customerId, int points, int availableBalance, String reason, Instant occurredAt) {}

    /** referral.rewarded */
    public record ReferralRewardedEvent(Long referrerCustomerId, Long refereeCustomerId, BigDecimal amount, Instant occurredAt) {}
}
