package com.dailymarket.platform.events;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Published by dm-order-app-service. All order events use the order id as the Kafka key, so they stay in order. */
public final class OrderEvents {
    private OrderEvents() {}

    public record OrderLineOption(String group, String choice, BigDecimal price) {}

    public record OrderLine(
            int lineNo, Long productId, Long variantId, String productSlug, String sku, String name,
            int quantity, boolean soldByWeight, Integer estGrams, BigDecimal unitPrice, BigDecimal optionsPrice,
            BigDecimal lineTotal, String substitution, List<OrderLineOption> options) {}

    public record OrderTotals(
            BigDecimal subtotal, BigDecimal discount, BigDecimal promoTotal, BigDecimal shipping, BigDecimal sst,
            int pointsUsed, BigDecimal pointsAmount, BigDecimal walletAmount, BigDecimal total,
            BigDecimal weightHold, int pointsToEarn) {}

    /** type "delivery" or "pickup"; method e.g. "standard", "express", "scheduled". */
    public record Fulfilment(
            String type, String method, LocalDate date, String slotCode, Long zoneId, Long pickupStoreId, String postcode) {}

    /** order.placed. {@code cartId} is the cart the order came from (dm-cart-app-service removes the ordered lines). */
    public record OrderCreatedEvent(
            Long orderId, UUID publicId, String orderNumber, Long customerId, String cartId, String paymentMethod,
            String couponCode, OrderTotals totals, Fulfilment fulfilment, List<OrderLine> items, Instant occurredAt) {}

    /** order.status_changed. Statuses: ordered, confirmed, packed, in_transit, delivered, canceled. */
    public record OrderStatusChangedEvent(
            Long orderId, String orderNumber, Long customerId, String fromStatus, String toStatus,
            String actorType, Long actorId, String note, Instant occurredAt) {}

    /** order.adjusted: weights / substitutions changed the total after packing. settlement: refund, charge, cod_amount, none. */
    public record OrderAdjustedEvent(
            Long orderId, String orderNumber, Long customerId, String paymentMethod, BigDecimal previousTotal,
            BigDecimal finalTotal, BigDecimal difference, String settlement, Instant occurredAt) {}

    /** order.canceled: release stock, slot, coupon, points and wallet; void or refund payment. */
    public record OrderCanceledEvent(
            Long orderId, String orderNumber, Long customerId, String reason, String paymentMethod,
            int pointsUsed, BigDecimal walletAmount, String couponCode, Instant occurredAt) {}

    /** order.delivered: release earned points, unlock reviews, open the claim window. */
    public record OrderDeliveredEvent(
            Long orderId, String orderNumber, Long customerId, BigDecimal total, int pointsToEarn,
            List<Long> productIds, Instant occurredAt) {}
}
