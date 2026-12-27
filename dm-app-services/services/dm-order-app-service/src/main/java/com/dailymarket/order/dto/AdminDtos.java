package com.dailymarket.order.dto;

import com.dailymarket.order.dto.OrderDtos.HistoryView;
import com.dailymarket.order.dto.OrderDtos.OrderItemView;
import com.dailymarket.order.dto.OrderDtos.TrackingView;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/** Staff endpoints (admin.orders.*, admin.dashboard, admin.reports.*): dm-app-web/src/features/admin-ops/types.ts. */
public final class AdminDtos {
    private AdminDtos() {}

    private static final String STATUSES = "confirmed|packed|in_transit|delivered|canceled";
    public static final String STATUS_MESSAGE = "Choose confirmed, packed, in_transit, delivered or canceled";

    /** admin.orders.list filters (bound from the query string). */
    public record OrderListFilter(String q, String stage, String status, String payment, String method,
                                  LocalDate from, LocalDate to) {}

    public record PaymentStatusOnly(String status) {}

    /** AdminOrderRow. */
    public record AdminOrderRow(String id, OffsetDateTime createdAt, String status, String customerStatus,
                                PaymentStatusOnly payment, String paymentMethod, long itemCount, BigDecimal total,
                                OffsetDateTime deliveredAt, String customer, String phone, String email, String method,
                                LocalDate deliveryDate, String zoneId, String slot, String trackingNumber,
                                double hoursInStage, boolean lagging) {}

    public record UpdateStatusRequest(
            @NotBlank(message = STATUS_MESSAGE) @Pattern(regexp = STATUSES, message = STATUS_MESSAGE) String status,
            @Size(max = 500, message = "Keep the note under 500 characters") String note,
            @Size(max = 40) String driverId) {}

    public record StatusResponse(String id, String status, String statusLabel, TrackingView tracking, List<HistoryView> history) {}

    public record BulkStatusRequest(
            @NotEmpty(message = "Select at least one order") @Size(max = 100, message = "Up to 100 orders at a time") List<@NotBlank String> ids,
            @NotBlank(message = STATUS_MESSAGE) @Pattern(regexp = STATUSES, message = STATUS_MESSAGE) String status,
            @Size(max = 500, message = "Keep the note under 500 characters") String note) {}

    public record AdjustItem(
            @NotNull(message = "Choose an item") @Min(value = 0, message = "Choose an item") Integer index,
            @Min(value = 0, message = "Weight can't be negative") Integer actualGrams,
            @NotBlank(message = "Choose as-ordered, substituted or unavailable")
            @Pattern(regexp = "as-ordered|as_ordered|substituted|unavailable", message = "Choose as-ordered, substituted or unavailable") String outcome,
            @Size(max = 200) String substituteName) {}

    public record AdjustRequest(@NotEmpty(message = "Add at least one item") @Valid List<AdjustItem> items, @Size(max = 500) String note) {}

    public record AdjustResponse(String id, BigDecimal difference, @JsonProperty("final") BigDecimal finalTotal,
                                 String settlement, Object refund, BigDecimal chargedFromHold, List<OrderItemView> items) {}

    public record NoteRequest(@NotBlank(message = "Write a note first.") @Size(max = 2000, message = "Keep notes under 2000 characters") String text) {}

    public record EinvoiceActionRequest(
            @NotBlank(message = "Choose issue or reject") @Pattern(regexp = "issue|reject", message = "Choose issue or reject") String action,
            @Size(max = 300) String reason) {}

    public record StageCount(String id, long count, long lagging) {}

    public record Dashboard(long ordersToday, BigDecimal revenueToday, BigDecimal revenue7d, long orders7d,
                            Long lowStock, Long openClaims, Long activeCoupons, List<StageCount> stages) {}

    public record DayRow(LocalDate date, BigDecimal revenue, long orders) {}

    public record TopProduct(String productId, String name, long qty, BigDecimal sales) {}

    public record CouponUse(String code, long uses) {}

    public record SalesReport(int days, BigDecimal revenue, long orders, BigDecimal aov, BigDecimal refunds, BigDecimal sst,
                              List<DayRow> byDay, List<TopProduct> topProducts, List<CouponUse> coupons) {}
}
