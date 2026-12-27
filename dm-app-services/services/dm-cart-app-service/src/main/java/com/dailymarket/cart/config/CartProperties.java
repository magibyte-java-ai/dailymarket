package com.dailymarket.cart.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** {@code dm.cart.*}. */
@ConfigurationProperties(prefix = "dm.cart")
public record CartProperties(Duration guestTtl, Duration customerTtl, Duration processedEventTtl, Integer maxQtyPerLine,
                             Integer maxLines, String deliveryMethod) {

    public CartProperties {
        if (guestTtl == null) guestTtl = Duration.ofDays(30);
        if (customerTtl == null) customerTtl = Duration.ofDays(30);
        if (processedEventTtl == null) processedEventTtl = Duration.ofDays(7);
        if (maxQtyPerLine == null) maxQtyPerLine = 10;
        if (maxLines == null) maxLines = 100;
        if (deliveryMethod == null) deliveryMethod = "standard";
    }

    public Duration ttlFor(String cartId) {
        return cartId != null && cartId.startsWith("c-") ? customerTtl : guestTtl;
    }
}
