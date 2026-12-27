package com.dailymarket.platform.events;

import java.math.BigDecimal;
import java.time.Instant;

/** Published by dm-payment-app-service. Keyed by order id. */
public final class PaymentEvents {
    private PaymentEvents() {}

    /** payment.authorized (COD orders are "authorized" immediately with method cod). */
    public record PaymentAuthorizedEvent(
            Long orderId, String orderNumber, Long paymentIntentId, String method, BigDecimal amount, Instant occurredAt) {}

    /** payment.failed */
    public record PaymentFailedEvent(Long orderId, String orderNumber, String method, String reason, Instant occurredAt) {}

    /** refund.completed. destination: original or wallet. */
    public record RefundCompletedEvent(
            Long orderId, String orderNumber, Long refundId, Long customerId, BigDecimal amount,
            String destination, String reason, Instant occurredAt) {}
}
