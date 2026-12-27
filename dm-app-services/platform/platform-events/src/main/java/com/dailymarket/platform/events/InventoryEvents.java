package com.dailymarket.platform.events;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** Published by dm-inventory-app-service. */
public final class InventoryEvents {
    private InventoryEvents() {}

    /** stock.changed: available quantity after any movement. {@code unit} is "each" or "gram". */
    public record InventoryUpdatedEvent(
            Long storeId, Long productId, Long variantId, String unit, BigDecimal available,
            boolean inStock, boolean low, Instant occurredAt) {}

    /** stock.restocked: a product went from out of stock to in stock (back-in-stock alerts). */
    public record RestockedEvent(Long storeId, Long productId, Long variantId, Instant occurredAt) {}

    /** reservation.failed: stock could not be reserved for an order (dm-order-app-service cancels it). */
    public record StockReservationFailedEvent(Long orderId, String orderNumber, List<ShortLine> lines, Instant occurredAt) {
        public record ShortLine(Long productId, Long variantId, BigDecimal requested, BigDecimal available) {}
    }
}
