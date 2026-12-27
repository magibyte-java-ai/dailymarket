package com.dailymarket.content.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** {@code dm.content.*}: public base URL for banner images stored as keys ("banners/x.webp"). */
@ConfigurationProperties(prefix = "dm.content")
public record ContentProperties(@DefaultValue("https://cdn.dailymarket.com.my/") String mediaBaseUrl) {

    public String url(String keyOrUrl) {
        if (keyOrUrl == null || keyOrUrl.isBlank()) return null;
        // absolute URLs, data URLs and site paths ("/img/products/x.png", the storefront's own assets) are kept
        if (keyOrUrl.startsWith("http://") || keyOrUrl.startsWith("https://") || keyOrUrl.startsWith("#")
                || keyOrUrl.startsWith("/") || keyOrUrl.startsWith("data:")) return keyOrUrl;
        String base = mediaBaseUrl.endsWith("/") ? mediaBaseUrl : mediaBaseUrl + "/";
        return base + (keyOrUrl.startsWith("/") ? keyOrUrl.substring(1) : keyOrUrl);
    }

    public String key(String urlOrKey) {
        if (urlOrKey == null || urlOrKey.isBlank()) return null;
        String base = mediaBaseUrl.endsWith("/") ? mediaBaseUrl : mediaBaseUrl + "/";
        return urlOrKey.startsWith(base) ? urlOrKey.substring(base.length()) : urlOrKey;
    }
}