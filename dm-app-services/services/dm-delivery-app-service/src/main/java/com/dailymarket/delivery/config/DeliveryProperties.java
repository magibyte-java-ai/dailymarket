package com.dailymarket.delivery.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** dm.delivery.* */
@ConfigurationProperties(prefix = "dm.delivery")
public record DeliveryProperties(Help help, Integer pickupDates, Integer locationResults) {

    public record Help(String whatsapp, String phone) {}

    public Help helpOrDefault() {
        return help == null ? new Help("https://wa.me/60123456789", "+60 3-1234 5678") : help;
    }

    public int pickupDatesOrDefault() {
        return pickupDates == null ? 7 : pickupDates;
    }

    public int locationResultsOrDefault() {
        return locationResults == null ? 20 : locationResults;
    }
}