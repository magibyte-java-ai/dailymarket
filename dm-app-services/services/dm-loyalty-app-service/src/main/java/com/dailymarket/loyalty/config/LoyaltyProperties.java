package com.dailymarket.loyalty.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code dm.loyalty.*}.
 *
 * @param storefrontUrl public storefront origin used for referral share links ({@code <url>/?ref=CODE}); env STOREFRONT_URL
 */
@ConfigurationProperties(prefix = "dm.loyalty")
public record LoyaltyProperties(@DefaultValue("http://localhost:5173") String storefrontUrl) {

    public String shareUrl(String code) {
        String base = storefrontUrl == null ? "" : storefrontUrl.replaceAll("/+$", "");
        return base + "/?ref=" + java.net.URLEncoder.encode(code, java.nio.charset.StandardCharsets.UTF_8);
    }
}
