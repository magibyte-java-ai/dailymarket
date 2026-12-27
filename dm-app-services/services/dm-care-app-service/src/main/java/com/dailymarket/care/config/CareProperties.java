package com.dailymarket.care.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** dm.care.*: contact form throttling (the gateway rate-limits too) and the ticket date zone. */
@ConfigurationProperties(prefix = "dm.care")
public record CareProperties(Integer contactPerEmailPer10Min, String timezone) {

    public int contactLimit() {
        return contactPerEmailPer10Min == null ? 3 : contactPerEmailPer10Min;
    }

    public String zone() {
        return timezone == null ? "Asia/Kuala_Lumpur" : timezone;
    }
}