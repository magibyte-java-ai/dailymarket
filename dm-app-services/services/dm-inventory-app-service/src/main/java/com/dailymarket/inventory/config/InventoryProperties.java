package com.dailymarket.inventory.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** {@code dm.inventory.*}. */
@ConfigurationProperties(prefix = "dm.inventory")
public record InventoryProperties(String defaultStore, Long expirySweepMs, String notificationTemplate) {

    public InventoryProperties {
        if (defaultStore == null || defaultStore.isBlank()) defaultStore = "mont-kiara";
        if (expirySweepMs == null) expirySweepMs = 60_000L;
        if (notificationTemplate == null || notificationTemplate.isBlank()) notificationTemplate = "stock.back_in_stock";
    }
}
