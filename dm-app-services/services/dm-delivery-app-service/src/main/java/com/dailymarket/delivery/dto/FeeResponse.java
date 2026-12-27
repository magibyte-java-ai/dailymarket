package com.dailymarket.delivery.dto;

import java.math.BigDecimal;

/**
 * { fee, freeOver, available, slotAvailable, zoneId, zoneName, reason } (CONVENTIONS §4). zoneName is the zone's
 * name ("KL City Centre"), null when there is no zone (dm-customer-app-service shows it as the address zone hint).
 */
public record FeeResponse(BigDecimal fee, BigDecimal freeOver, boolean available, boolean slotAvailable, Long zoneId,
                          String zoneName, String reason) {

    public FeeResponse(BigDecimal fee, BigDecimal freeOver, boolean available, boolean slotAvailable, Long zoneId, String reason) {
        this(fee, freeOver, available, slotAvailable, zoneId, null, reason);
    }

    public FeeResponse withZoneName(String name) {
        return new FeeResponse(fee, freeOver, available, slotAvailable, zoneId, name, reason);
    }
}