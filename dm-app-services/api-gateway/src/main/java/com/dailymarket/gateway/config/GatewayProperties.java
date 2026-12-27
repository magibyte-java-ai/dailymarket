package com.dailymarket.gateway.config;

import java.util.List;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code dm.gateway.*}: everything environment-specific about the gateway (Twelve-Factor).
 *
 * @param services     service name → base URL (identity → http://dm-identity-app-service:8081)
 * @param corsOrigins  storefront (Next.js) and admin (Vite) origins allowed to call the API from a browser
 * @param rateLimit    token-bucket limits per caller (user id, or IP for guests)
 * @param jwt          token validation settings, identical to the services'
 */
@ConfigurationProperties(prefix = "dm.gateway")
public record GatewayProperties(
        Map<String, String> services,
        List<String> corsOrigins,
        RateLimit rateLimit,
        Jwt jwt) {

    public record RateLimit(Limit standard, Limit auth, Limit admin) {}

    /** @param replenishRate tokens per second; @param burstCapacity bucket size */
    public record Limit(int replenishRate, int burstCapacity) {}

    public record Jwt(String issuer, String audience, String jwkSetUri) {}

    public String url(String service) {
        String url = services == null ? null : services.get(service);
        if (url == null) throw new IllegalStateException("Missing dm.gateway.services." + service);
        return url;
    }
}
