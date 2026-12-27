package com.dailymarket.inventory.service;

import com.dailymarket.inventory.client.CatalogClient.Product;
import com.dailymarket.inventory.config.InventoryProperties;
import com.dailymarket.inventory.domain.StockAlert;
import com.dailymarket.inventory.repository.StockAlertRepository;
import com.dailymarket.inventory.repository.StockCommands;
import com.dailymarket.inventory.repository.StockCommands.LevelState;
import com.dailymarket.platform.events.EventTypes;
import com.dailymarket.platform.events.InventoryEvents.InventoryUpdatedEvent;
import com.dailymarket.platform.events.InventoryEvents.RestockedEvent;
import com.dailymarket.platform.events.NotificationRequestedEvent;
import com.dailymarket.platform.persistence.outbox.OutboxPublisher;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Publishes the consequences of stock movements, inside the caller's transaction (outbox):
 * stock.changed for every level whose availability changed, stock.restocked for levels that went from 0 to more
 * than 0, and one notification.requested per waiting stock_alerts subscriber of a product that came back.
 */
@Component
public class StockChangePublisher {

    private final StockCommands commands;
    private final StockAlertRepository alerts;
    private final OutboxPublisher outbox;
    private final ProductCatalog catalog;
    private final InventoryProperties props;
    private final Clock clock;

    public StockChangePublisher(StockCommands commands, StockAlertRepository alerts, OutboxPublisher outbox,
                                ProductCatalog catalog, InventoryProperties props, Clock clock) {
        this.commands = commands;
        this.alerts = alerts;
        this.outbox = outbox;
        this.catalog = catalog;
        this.props = props;
        this.clock = clock;
    }

    /** Availability per level before a change. */
    public record Before(Map<Long, Integer> levels) {}

    public Before before(Collection<Long> productIds) {
        Map<Long, Integer> m = new HashMap<>();
        for (LevelState s : commands.states(Set.copyOf(productIds))) m.put(s.levelId(), s.available());
        return new Before(m);
    }

    /** @param known products already loaded by the caller (names for the notifications), may be empty */
    @Transactional(propagation = Propagation.MANDATORY)
    public int after(Collection<Long> productIds, Before before, Map<Long, Product> known) {
        Instant now = clock.instant();
        Map<Long, Integer> productBefore = new HashMap<>();
        Map<Long, Integer> productAfter = new HashMap<>();
        Map<Long, List<LevelState>> restockedLevels = new LinkedHashMap<>();
        for (LevelState s : commands.states(Set.copyOf(productIds))) {
            Integer was = before.levels().get(s.levelId());
            int prev = was == null ? 0 : was;
            productBefore.merge(s.productId(), Math.max(prev, 0), Integer::sum);
            productAfter.merge(s.productId(), Math.max(s.available(), 0), Integer::sum);
            if (was == null || was != s.available()) {
                outbox.publish("stock", s.variantId() != null ? s.variantId() : "p" + s.productId(), EventTypes.STOCK_CHANGED,
                        new InventoryUpdatedEvent(s.storeId(), s.productId(), s.variantId(), s.unit(),
                                BigDecimal.valueOf(s.available()), s.available() > 0, s.low(), now));
                if (prev <= 0 && s.available() > 0) restockedLevels.computeIfAbsent(s.productId(), k -> new ArrayList<>()).add(s);
            }
        }
        int sent = 0;
        Set<Long> backInStock = new LinkedHashSet<>();
        restockedLevels.forEach((productId, levels) -> {
            for (LevelState s : levels) {
                outbox.publish("stock", s.variantId() != null ? s.variantId() : "p" + s.productId(), EventTypes.STOCK_RESTOCKED,
                        new RestockedEvent(s.storeId(), s.productId(), s.variantId(), now));
            }
            if (productBefore.getOrDefault(productId, 0) <= 0 && productAfter.getOrDefault(productId, 0) > 0) backInStock.add(productId);
        });
        if (!backInStock.isEmpty()) {
            Map<Long, Product> names = new HashMap<>(known);
            List<Long> missing = backInStock.stream().filter(id -> !names.containsKey(id)).toList();
            names.putAll(catalog.byIdsOrEmpty(missing));
            for (Long productId : backInStock) sent += notifySubscribers(productId, names.get(productId), now);
        }
        return sent;
    }

    /** One notification.requested per waiting subscriber; marks them notified. */
    int notifySubscribers(long productId, Product product, Instant now) {
        List<StockAlert> waiting = alerts.lockWaiting(productId);
        for (StockAlert a : waiting) {
            Map<String, String> params = new LinkedHashMap<>();
            params.put("productId", product == null || product.slug() == null ? String.valueOf(productId) : product.slug());
            if (product != null && product.name() != null) params.put("productName", product.name());
            if (product != null && product.slug() != null) params.put("link", "#/product/" + product.slug());
            outbox.publish("notification", a.getCustomerId(), EventTypes.NOTIFICATION_REQUESTED,
                    new NotificationRequestedEvent(a.getCustomerId(), props.notificationTemplate(), params,
                            List.copyOf(a.getChannels()), "stock.back_in_stock:" + a.getId() + ":" + now.getEpochSecond(), now));
            a.setNotifiedAt(OffsetDateTime.ofInstant(now, ZoneOffset.UTC));
        }
        return waiting.size();
    }
}
