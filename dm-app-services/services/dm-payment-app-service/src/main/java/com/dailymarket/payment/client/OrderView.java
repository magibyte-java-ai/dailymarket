package com.dailymarket.payment.client;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * dm-order-app-service {@code GET /internal/orders/{orderNumber}} (CONVENTIONS §4). Only the fields payment needs;
 * the optional ones ({@code weightHold}, {@code amountDue}, {@code paymentStatus}, {@code paymentProvider},
 * {@code contact}, {@code fulfilment}) may be absent.
 */
public record OrderView(
        Long orderId, UUID publicId, String orderNumber, Long customerId, String status, OffsetDateTime createdAt,
        String paymentMethod, BigDecimal total, BigDecimal weightHold, BigDecimal finalTotal, BigDecimal amountDue,
        String paymentStatus, String paymentProvider, Contact contact, Fulfilment fulfilment) {

    public OrderView(Long orderId, UUID publicId, String orderNumber, Long customerId, String status, OffsetDateTime createdAt,
                     String paymentMethod, BigDecimal total, BigDecimal weightHold) {
        this(orderId, publicId, orderNumber, customerId, status, createdAt, paymentMethod, total, weightHold, null, null, null, null, null, null);
    }

    public record Contact(String fullName, String email, String phone) {}

    public record Fulfilment(String type, String method) {}

    /** What the customer owes: the weighed total once packed, otherwise the checkout total. */
    public BigDecimal due() {
        return amountDue != null ? amountDue : finalTotal != null ? finalTotal : total;
    }

    public boolean pickup() {
        return fulfilment != null && "pickup".equals(fulfilment.type());
    }
}