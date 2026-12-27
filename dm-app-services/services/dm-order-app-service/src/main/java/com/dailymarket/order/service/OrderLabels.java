package com.dailymarket.order.service;

import com.dailymarket.order.domain.PaymentMethod;
import java.util.List;
import java.util.Map;

/** Names the storefront shows (prototype commerce-ext.js / mocks payments.ts and delivery seed). */
public final class OrderLabels {

    /** The prototype's bank list (iPay88 FPX). */
    public static final List<String> FPX_BANKS = List.of("Maybank2u", "CIMB Clicks", "Public Bank", "RHB Now",
            "Hong Leong Connect", "AmOnline", "Bank Islam", "BSN");

    /** e-wallet code → name. */
    public static final Map<String, String> EWALLETS = Map.of("tng", "Touch 'n Go eWallet", "grabpay", "GrabPay",
            "shopeepay", "ShopeePay", "boost", "Boost");

    private static final Map<String, String> METHODS = Map.of("standard", "Normal Delivery", "express", "Express Delivery",
            "scheduled", "Scheduled Delivery", "special", "Special Delivery", "pickup", "Self Pickup");

    private OrderLabels() {}

    public static String deliveryMethod(String code) {
        return METHODS.getOrDefault(code == null ? "" : code, "This delivery option");
    }

    /** payment.method: "iPay88 · Online Banking (FPX) · Maybank2u", "Cash on delivery"... */
    public static String payment(PaymentMethod method, String provider) {
        return switch (method) {
            case COD -> "Cash on delivery";
            case CARD -> "iPay88 · Credit / Debit Card" + (provider == null || provider.isBlank() || "new".equals(provider) ? "" : " (" + provider + ")");
            case EWALLET -> "iPay88 · " + EWALLETS.getOrDefault(provider == null ? "" : provider.toLowerCase(), "e-wallet");
            case FPX -> "iPay88 · Online Banking (FPX)" + (provider == null || provider.isBlank() ? "" : " · " + provider);
        };
    }

    public static String digits(String orderNumber) {
        return orderNumber == null ? "" : orderNumber.replaceAll("\\D", "");
    }

    /** Tracking number shown before (and alongside) the dm-delivery-app-service shipment: DMX00 + the order digits. */
    public static String trackingNumber(String orderNumber) {
        return "DMX00" + digits(orderNumber);
    }

    /** Six-digit code the customer shows at the pick-up counter (stable per order). */
    public static String collectionCode(String orderNumber) {
        String d = digits(orderNumber);
        if (d.isEmpty()) return null;
        long n = Long.parseLong(d.length() > 15 ? d.substring(d.length() - 15) : d);
        return String.valueOf(100000 + Math.floorMod(n * 7919L, 900000L));
    }
}
