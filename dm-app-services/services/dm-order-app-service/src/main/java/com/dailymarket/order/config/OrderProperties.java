package com.dailymarket.order.config;

import java.math.BigDecimal;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code dm.order.*}
 *
 * @param laggingHours hours in a stage before an order is "lagging" on the ops board (prototype store.js
 *                     STAGES.lagAfterHours: ordered 2, confirmed 12, packed 6, in_transit 8); stages without an entry
 *                     (delivered, canceled) never lag
 */
@ConfigurationProperties(prefix = "dm.order")
public record OrderProperties(
        @DefaultValue("300.00") BigDecimal codMaxAmount,
        @DefaultValue("0.10") BigDecimal weightHoldRate,
        @DefaultValue("1") int pointsPerRinggit,
        @DefaultValue("15") int sagaTimeoutMinutes,
        String piiKey,
        Map<String, Double> laggingHours) {

    public static final Map<String, Double> DEFAULT_LAGGING = Map.of("ordered", 2.0, "confirmed", 12.0, "packed", 6.0, "in_transit", 8.0);

    public OrderProperties {
        laggingHours = laggingHours == null || laggingHours.isEmpty() ? DEFAULT_LAGGING : Map.copyOf(laggingHours);
    }

    /** null = this stage never lags. */
    public Double laggingHoursFor(String status) {
        return laggingHours.get(status);
    }
}
