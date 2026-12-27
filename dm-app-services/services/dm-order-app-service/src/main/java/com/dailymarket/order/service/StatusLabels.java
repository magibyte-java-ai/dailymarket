package com.dailymarket.order.service;

import com.dailymarket.order.domain.OrderStatus;
import java.util.Locale;
import java.util.Map;
import org.springframework.context.i18n.LocaleContextHolder;

/**
 * Status labels. {@link #label} is the customer's wording (order-view.ts statusLabel: "Order placed", "Ready for
 * pickup", "Collected") in the caller's Accept-Language (en, zh, ms; English fallback); {@link #adminLabel} is the
 * ops board's stage name (admin-ops logic.ts ORDER_STATUS_LABEL: "Ordered", "Out for delivery"...).
 */
public final class StatusLabels {

    private static final Map<String, Map<String, String>> LABELS = Map.of(
            "en", Map.of("pending_payment", "Awaiting payment", "ordered", "Order placed", "confirmed", "Confirmed",
                    "packed", "Packed", "in_transit", "Out for delivery", "in_transit_pickup", "Ready for pickup",
                    "delivered", "Delivered", "delivered_pickup", "Collected", "canceled", "Canceled"),
            "zh", Map.of("pending_payment", "等待付款", "ordered", "已下单", "confirmed", "已确认",
                    "packed", "已打包", "in_transit", "派送中", "in_transit_pickup", "可取货",
                    "delivered", "已送达", "delivered_pickup", "已取货", "canceled", "已取消"),
            "ms", Map.of("pending_payment", "Menunggu bayaran", "ordered", "Pesanan dibuat", "confirmed", "Disahkan",
                    "packed", "Dibungkus", "in_transit", "Dalam penghantaran", "in_transit_pickup", "Sedia diambil",
                    "delivered", "Dihantar", "delivered_pickup", "Telah diambil", "canceled", "Dibatalkan"));

    private static final Map<OrderStatus, String> ADMIN = Map.of(
            OrderStatus.PENDING_PAYMENT, "Awaiting payment", OrderStatus.ORDERED, "Ordered", OrderStatus.CONFIRMED, "Confirmed",
            OrderStatus.PACKED, "Packed", OrderStatus.IN_TRANSIT, "Out for delivery", OrderStatus.DELIVERED, "Delivered",
            OrderStatus.CANCELED, "Canceled");

    private StatusLabels() {}

    public static String label(OrderStatus status, boolean pickup) {
        Locale locale = LocaleContextHolder.getLocale();
        String lang = locale == null ? "en" : locale.getLanguage();
        Map<String, String> labels = LABELS.getOrDefault(lang, LABELS.get("en"));
        boolean pickupWording = pickup && (status == OrderStatus.IN_TRANSIT || status == OrderStatus.DELIVERED);
        String key = status.dbValue() + (pickupWording ? "_pickup" : "");
        return labels.getOrDefault(key, LABELS.get("en").get(key));
    }

    /** Ops board wording; a pickup order "in transit" is "Ready for pickup". */
    public static String adminLabel(OrderStatus status, boolean pickup) {
        if (status == OrderStatus.IN_TRANSIT && pickup) return "Ready for pickup";
        return ADMIN.get(status);
    }
}
