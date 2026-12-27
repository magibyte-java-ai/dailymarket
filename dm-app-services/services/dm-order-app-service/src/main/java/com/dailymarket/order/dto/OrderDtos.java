package com.dailymarket.order.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import lombok.Builder;

/** Order read models (dm-app-web/src/api/types.ts: Order, OrderItem, Totals, Fulfilment, EInvoice, RefundRecord...). */
public final class OrderDtos {
    private OrderDtos() {}

    /** Order; the staff view (admin.orders.get) adds customer, shipment and customerNotes (AdminOrder). */
    @Builder(toBuilder = true)
    public record OrderView(
            String id,
            String status,
            String statusLabel,
            String customerStatus,
            PaymentInfo payment,
            PaymentMethodView paymentMethod,
            OffsetDateTime createdAt,
            List<OrderItemView> items,
            TotalsView totals,
            String coupon,
            FulfilmentView fulfilment,
            ContactView contact,
            TrackingView tracking,
            boolean canCancel,
            BigDecimal hold,
            boolean holdReleased,
            int pointsToEarn,
            int pointsCredited,
            EinvoiceView einvoice,
            List<AdjustmentView> adjustments,
            List<RefundView> refunds,
            List<NoteView> notes,
            List<HistoryView> history,
            ConsentView consent,
            BigDecimal finalTotal,
            String cancelReason,
            @JsonInclude(JsonInclude.Include.NON_NULL) CustomerRef customer,
            @JsonInclude(JsonInclude.Include.NON_NULL) Map<String, Object> shipment,
            @JsonInclude(JsonInclude.Include.NON_NULL) List<NoteView> customerNotes) {}

    public record OrderItemView(
            String productId, String name, String image, String variant, String cut, List<String> addons, int qty,
            BigDecimal unitPrice, BigDecimal unitExtra, BigDecimal lineTotal, boolean weighed, Integer estGrams,
            Integer actualGrams, String substitution, String outcome, String substituteName, BigDecimal finalTotal,
            boolean reviewed) {}

    public record PromotionView(String id, String name, BigDecimal amount) {}

    @Builder
    public record TotalsView(
            int itemCount, BigDecimal subtotal, BigDecimal discount, List<PromotionView> promotions, BigDecimal promoTotal,
            BigDecimal shipping, BigDecimal shippingSaved, BigDecimal sst, BigDecimal taxRate, int pointsUsed,
            BigDecimal pointsAmount, BigDecimal walletAmount, BigDecimal total, BigDecimal weightHold, int pointsToEarn,
            BigDecimal freeOver, BigDecimal amountToFreeShipping, BigDecimal finalTotal, String currency) {}

    public record ZoneView(String id, String name) {}

    /** Address (id "new" for an address typed at checkout). */
    public record AddressView(String id, String label, String fullName, String phone, String line1, String line2,
                              String city, String state, String postcode, ZoneView zone) {}

    public record StoreView(String id, String name, String address, String hours) {}

    public record FulfilmentView(String type, String method, LocalDate date, String slot, AddressView address,
                                 StoreView store, ZoneView zone, List<String> handling, String note) {}

    public record ContactView(String fullName, String email, String phone) {}

    public record DriverView(String name, String phone, String vehicle) {}

    public record TrackingView(String number, String carrier, DriverView driver, String collectionCode) {}

    /** status: unpaid | pending | paid | cod_due | failed | refunded | partially_refunded. */
    public record PaymentInfo(String status, String method, OffsetDateTime paidAt) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PaymentMethodView(String type, String bank, String card, String wallet) {}

    public record EinvoiceView(String name, String tin, String idNo, String email, String address, String status,
                               String uin, OffsetDateTime issuedAt) {}

    public record AdjustmentView(OffsetDateTime at, BigDecimal amount, String by, String note, BigDecimal charged, String settlement) {}

    public record RefundView(String id, BigDecimal amount, String to, String reason, OffsetDateTime at, String status) {}

    /** Shown after a cancellation. */
    public record RefundInfo(String status, BigDecimal amount, String method, OffsetDateTime requestedAt) {}

    public record NoteView(String text, String by, OffsetDateTime at) {}

    public record HistoryView(String status, OffsetDateTime at, String by, String note) {}

    public record ConsentView(boolean pdpa, boolean marketing) {}

    public record CustomerRef(String id, String name, String email, String phone, long orders, boolean blocked) {}

    public record FirstItem(String name, String image) {}

    public record SummaryFulfilment(String type, String method, LocalDate date, String slot) {}

    /** OrderSummary + deliveredAt (orders.mine). */
    public record OrderSummaryDto(String id, String status, String customerStatus, OffsetDateTime createdAt,
                                  BigDecimal total, long itemCount, FirstItem firstItem, String paymentStatus,
                                  SummaryFulfilment fulfilment, OffsetDateTime deliveredAt, boolean canCancel) {}

    public record CancelRequest(
            @NotBlank(message = "Tell us why you're canceling") @Size(max = 200) String reason,
            @Size(max = 500) String note) {}

    public record CancelResponse(OrderView order, RefundInfo refund, String message) {}

    public record Skipped(String productId, String name, String reason) {}

    public record ReorderResponse(int added, List<Skipped> skipped, String cartId) {}

    public record DocumentLink(String url, OffsetDateTime expiresAt) {}

    /** {@code POST /internal/customers/order-stats} (dm-customer-app-service admin list / export). */
    public record CustomerStatsRequest(@jakarta.validation.constraints.NotNull @jakarta.validation.constraints.Size(max = 500, message = "Up to 500 customers at a time") List<Long> customerIds) {}

    public record CustomerOrderStats(Long customerId, long orders, BigDecimal spent, OffsetDateTime lastOrderAt) {}

    /** {@code PUT /internal/orders/{n}/payment-method} (dm-payment-app-service: "choose another method"). */
    public record PaymentMethodChange(@NotBlank String type, String provider) {}
}
