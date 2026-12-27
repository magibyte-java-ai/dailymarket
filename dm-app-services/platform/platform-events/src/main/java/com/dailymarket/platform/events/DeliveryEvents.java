package com.dailymarket.platform.events;

import java.time.Instant;

/** Published by dm-delivery-app-service. Keyed by order id. */
public final class DeliveryEvents {
    private DeliveryEvents() {}

    /** shipment.updated. status: pending, assigned, out_for_delivery, ready_for_pickup, delivered, failed, canceled. */
    public record ShipmentUpdatedEvent(
            Long orderId, String orderNumber, Long shipmentId, String status, String trackingNumber,
            String driverName, Instant occurredAt) {}
}
