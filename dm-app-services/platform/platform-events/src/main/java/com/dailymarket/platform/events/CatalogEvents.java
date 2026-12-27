package com.dailymarket.platform.events;

import java.time.Instant;

/** Published by dm-catalog-app-service and dm-content-app-service. */
public final class CatalogEvents {
    private CatalogEvents() {}

    /** product.changed (catalog). {@code version} lets projectors ignore stale or replayed events. */
    public record ProductChangedEvent(
            Long productId, String slug, String name, String status, boolean deleted, long version, Instant occurredAt) {}

    /** category.changed (catalog) */
    public record CategoryChangedEvent(Long categoryId, String slug, boolean deleted, Instant occurredAt) {}

    /** banner.changed (content) */
    public record BannerChangedEvent(Long bannerId, boolean deleted, Instant occurredAt) {}
}
