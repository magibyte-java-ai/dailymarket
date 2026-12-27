package com.dailymarket.order.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * {@code GET /internal/orders/{orderNumber}} and {@code /internal/orders/by-id/{orderId}} (CONVENTIONS §4).
 * Extra fields after the contract ({@code weightHold}, {@code finalTotal}, {@code paymentStatus}, {@code amountDue},
 * {@code contactEmail}, {@code contactPhone}, {@code paymentProvider}, {@code history}, {@code address},
 * {@code refunds}, {@code pickupStoreCode}, {@code cartId}) are additive; callers ignore what they don't know.
 */
public record InternalOrderDto(
        Long orderId, UUID publicId, String orderNumber, Long customerId, String status, OffsetDateTime createdAt,
        OffsetDateTime deliveredAt, String paymentMethod, BigDecimal total, Fulfilment fulfilment, List<Item> items,
        BigDecimal weightHold, BigDecimal finalTotal, BigDecimal amountDue, String paymentStatus,
        String contactEmail, String contactPhone, Contact contact, String paymentProvider,
        List<History> history, Address address, List<Refund> refunds, String pickupStoreCode, String cartId) {

    /** The order's contact (dm-delivery-app-service matches it for guest tracking). */
    public record Contact(String fullName, String email, String phone) {}

    public record Fulfilment(String type, String method, LocalDate date, String slotCode, String postcode) {}

    /** {@code finalTotal}: the line after weighing / substitution (null until packed). */
    public record Item(Long orderItemId, Long productId, Long variantId, String name, int quantity, BigDecimal lineTotal,
                       BigDecimal finalTotal, String productSlug, String variantLabel) {}

    /** Status timeline; {@code by}: customer | staff | system | driver. */
    public record History(String status, OffsetDateTime at, String by, String note) {}

    /** Delivery address (null for pickup orders). */
    public record Address(String fullName, String phone, String line1, String line2, String city, String postcode) {}

    /** From dm-payment-app-service (empty when it doesn't answer). */
    public record Refund(BigDecimal amount, String status, String to, OffsetDateTime at) {}
}
