package com.dailymarket.catalog.service;

import com.dailymarket.catalog.domain.Category;
import com.dailymarket.catalog.domain.Product;
import com.dailymarket.platform.events.CatalogEvents.CategoryChangedEvent;
import com.dailymarket.platform.events.CatalogEvents.ProductChangedEvent;
import com.dailymarket.platform.events.EventTypes;
import com.dailymarket.platform.persistence.outbox.OutboxPublisher;
import java.time.Instant;
import org.springframework.stereotype.Component;

/**
 * Outbox events of dm-catalog-app-service (topics dm.catalog.product.changed.v1 and dm.catalog.category.changed.v1).
 * Must be called inside the transaction that made the change. ProductChangedEvent.version is the change time in
 * epoch milliseconds (products has no version column), so projectors can drop stale or replayed events.
 */
@Component
public class CatalogEventPublisher {

    private final OutboxPublisher outbox;

    public CatalogEventPublisher(OutboxPublisher outbox) {
        this.outbox = outbox;
    }

    public void productChanged(Product p, boolean deleted) {
        Instant now = Instant.now();
        outbox.publish("product", p.getId(), EventTypes.PRODUCT_CHANGED, new ProductChangedEvent(
                p.getId(), p.getSlug(), p.getName(), p.getStatus().dbValue(), deleted, now.toEpochMilli(), now));
    }

    public void categoryChanged(Category c, boolean deleted) {
        outbox.publish("category", c.getId(), EventTypes.CATEGORY_CHANGED,
                new CategoryChangedEvent(c.getId(), c.getSlug(), deleted, Instant.now()));
    }
}
