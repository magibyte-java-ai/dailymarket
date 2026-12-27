package com.dailymarket.delivery.dto;

import java.math.BigDecimal;

/**
 * DeliveryMethod { id, label, group: delivery|pickup, fee, baseFee, available, freeOver, note, icon, detail }.
 * baseFee is the zone's list price before free-delivery rules (the method's default fee without a zone; null when
 * the zone doesn't offer it).
 */
public record MethodOption(String id, String label, String group, BigDecimal fee, BigDecimal baseFee, boolean available,
                           BigDecimal freeOver, String note, String icon, String detail) {}