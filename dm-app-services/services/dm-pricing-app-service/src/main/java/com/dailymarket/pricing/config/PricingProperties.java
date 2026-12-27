package com.dailymarket.pricing.config;

import java.time.ZoneId;
import java.util.Map;
import java.util.Optional;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code dm.pricing.*}. {@code categories} maps catalog category slugs to their catalog id and tax class, because the
 * quote contract carries only {@code categorySlug} while promotions store {@code category_id} and SST depends on the
 * category's tax class (both owned by dm-catalog-app-service).
 */
@ConfigurationProperties(prefix = "dm.pricing")
public record PricingProperties(String zone, Integer rulesCacheSeconds, Map<String, Category> categories) {

    public PricingProperties {
        if (zone == null || zone.isBlank()) zone = "Asia/Kuala_Lumpur";
        if (rulesCacheSeconds == null) rulesCacheSeconds = 30;
        if (categories == null) categories = Map.of();
    }

    public ZoneId zoneId() {
        return ZoneId.of(zone);
    }

    public Optional<Long> categoryId(String slug) {
        if (slug == null) return Optional.empty();
        Category c = categories.get(slug);
        return Optional.ofNullable(c == null ? null : c.id());
    }

    public Optional<String> categorySlug(Long id) {
        if (id == null) return Optional.empty();
        return categories.entrySet().stream()
                .filter(e -> id.equals(e.getValue().id()))
                .map(Map.Entry::getKey)
                .findFirst();
    }

    public String taxClass(String slug) {
        if (slug == null) return "exempt";
        Category c = categories.get(slug);
        return c == null || c.taxClass() == null ? "exempt" : c.taxClass();
    }

    public record Category(Long id, String taxClass) {}
}
