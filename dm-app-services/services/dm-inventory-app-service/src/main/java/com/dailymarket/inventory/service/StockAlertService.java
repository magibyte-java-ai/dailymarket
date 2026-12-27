package com.dailymarket.inventory.service;

import com.dailymarket.inventory.client.CatalogClient.Product;
import com.dailymarket.inventory.domain.StockAlert;
import com.dailymarket.inventory.domain.StockAvailability;
import com.dailymarket.inventory.dto.InventoryDtos.StockAlertView;
import com.dailymarket.inventory.repository.StockAlertRepository;
import com.dailymarket.inventory.repository.StockAvailabilityRepository;
import com.dailymarket.platform.error.ApiException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** stock.notify / stock.unnotify. The API uses product slugs; stock_alerts stores catalog product ids. */
@Service
public class StockAlertService {

    private static final List<String> DEFAULT_CHANNELS = List.of("email", "push");

    private final StockAlertRepository alerts;
    private final StockAvailabilityRepository availability;
    private final ProductCatalog catalog;

    public StockAlertService(StockAlertRepository alerts, StockAvailabilityRepository availability, ProductCatalog catalog) {
        this.alerts = alerts;
        this.availability = availability;
        this.catalog = catalog;
    }

    /**
     * Subscribing again re-arms an alert that was already sent and replaces the channels. A product that can be
     * bought now is refused with 422 IN_STOCK (prototype: "Good news: this item is in stock now.").
     */
    @Transactional
    public StockAlertView subscribe(long customerId, String slug, List<String> channels) {
        Product p = catalog.requireBySlug(slug);
        if (inStock(availability.findByProductIdIn(List.of(p.productId())), p)) {
            throw ApiException.businessRule("IN_STOCK", "Good news: this item is in stock now.");
        }
        StockAlert a = alerts.findByCustomerIdAndProductId(customerId, p.productId()).orElseGet(() -> {
            StockAlert n = new StockAlert();
            n.setCustomerId(customerId);
            n.setProductId(p.productId());
            return n;
        });
        a.setNotifiedAt(null);
        Set<String> wanted = new LinkedHashSet<>(channels == null || channels.isEmpty() ? DEFAULT_CHANNELS : channels);
        a.getChannels().retainAll(wanted);
        a.getChannels().addAll(wanted);
        alerts.save(a);
        return new StockAlertView(p.slug(), true, List.copyOf(a.getChannels()));
    }

    /** In stock when any size can be bought: a pack level with units, or a grams pool holding the smallest weight. */
    static boolean inStock(List<StockAvailability> rows, Product p) {
        int smallest = p.variants() == null ? 1 : p.variants().stream()
                .filter(v -> v.grams() != null && v.grams() > 0).mapToInt(v -> v.grams()).min().orElse(1);
        for (StockAvailability r : rows) {
            int n = r.getAvailableQuantity() == null ? 0 : r.getAvailableQuantity();
            if (r.getVariantId() == null ? n >= smallest && n > 0 : n > 0) return true;
        }
        return false;
    }

    /** Idempotent: 204 whether or not there was an alert (or the product still exists). */
    @Transactional
    public void unsubscribe(long customerId, String slug) {
        Product p;
        try {
            p = catalog.requireBySlug(slug);
        } catch (ApiException e) {
            if (e.code() == com.dailymarket.platform.error.ErrorCode.NOT_FOUND) return;
            throw e;
        }
        alerts.findByCustomerIdAndProductId(customerId, p.productId()).ifPresent(alerts::delete);
    }

    /** True while the customer waits for a back-in-stock alert on this product (subscribed, not yet notified). */
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public boolean isWaiting(long customerId, long productId) {
        return alerts.findByCustomerIdAndProductId(customerId, productId).map(a -> a.getNotifiedAt() == null).orElse(false);
    }
}
