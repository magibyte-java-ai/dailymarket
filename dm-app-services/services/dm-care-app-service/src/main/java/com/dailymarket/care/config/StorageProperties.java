package com.dailymarket.care.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** dm.storage.*: where uploaded photos go. local = a folder (dev); production plugs in an object-store implementation. */
@ConfigurationProperties(prefix = "dm.storage")
public record StorageProperties(String type, String localDir, String publicBaseUrl, Long maxBytes) {

    public long maxBytesOrDefault() {
        return maxBytes == null ? 5L * 1024 * 1024 : maxBytes;
    }
}