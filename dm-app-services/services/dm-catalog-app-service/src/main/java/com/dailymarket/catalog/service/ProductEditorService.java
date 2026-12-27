package com.dailymarket.catalog.service;

import com.dailymarket.catalog.client.InventoryClient;
import com.dailymarket.catalog.domain.ProductSource;
import com.dailymarket.catalog.dto.AdminProduct;
import com.dailymarket.catalog.dto.ProductInput;
import com.dailymarket.platform.error.ApiException;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * admin.products.save: saves the product (one transaction), then writes the editor's stock numbers to
 * dm-inventory-app-service (stock is owned there) and returns the product as the editor shows it.
 *
 * <p>Stock sync, after the commit: packs set each size's units; weighed products share one pool in grams, set to
 * the first priced weight's stock × its weight (reading it back gives that stock again for that size). Only
 * numbers that differ from inventory's are sent. If inventory is unavailable the product is still saved; the
 * response then carries the stock inventory reports and the failure is logged.
 */
@Service
public class ProductEditorService {

    private static final Logger log = LoggerFactory.getLogger(ProductEditorService.class);

    private final ProductAdminService admin;
    private final AdminProductQueryService query;
    private final StockService stock;
    private final InventoryClient inventory;

    public ProductEditorService(ProductAdminService admin, AdminProductQueryService query, StockService stock, InventoryClient inventory) {
        this.admin = admin;
        this.query = query;
        this.stock = stock;
        this.inventory = inventory;
    }

    public AdminProduct save(String id, ProductInput input) {
        return save(id, input, ProductSource.ADDED, true, false);
    }

    public AdminProduct save(String id, ProductInput input, ProductSource source, boolean requirePhoto, boolean skipUnknownPhotos) {
        ProductAdminService.Saved saved = admin.save(id, input, source, requirePhoto, skipUnknownPhotos);
        syncStock(saved);
        return detail(saved.slug());
    }

    public AdminProduct detail(String slug) {
        List<AdminProduct> found = admin.details(List.of(slug));
        if (found.isEmpty()) throw ApiException.notFound("Product", slug);
        return query.withStock(found).getFirst();
    }

    void syncStock(ProductAdminService.Saved saved) {
        try {
            List<StockService.Size> sizes = admin.sizes(List.of(saved.slug()));
            Map<String, Integer> current = new HashMap<>();
            Map<Long, StockService.Stock> stocks = stock.stock(sizes);
            for (StockService.Size s : sizes) {
                StockService.Stock st = stocks.getOrDefault(s.productId(), StockService.Stock.UNKNOWN);
                if (!st.known()) return;   // inventory down: leave stock as it is
                current.put(s.code().toLowerCase(Locale.ROOT), st.of(s.variantId()));
            }
            if (saved.weighed()) {
                ProductRules.Size first = saved.sizes().stream().filter(ProductRules.Size::pricePoint).findFirst()
                        .orElse(saved.sizes().isEmpty() ? null : saved.sizes().getFirst());
                if (first == null || first.grams() == null) return;
                Integer now = current.get(first.code().toLowerCase(Locale.ROOT));
                if (now == null || now != first.stock()) {
                    inventory.setStock(saved.slug(), "all", first.stock() * first.grams(), "Product editor");
                }
                return;
            }
            for (ProductRules.Size s : saved.sizes()) {
                Integer now = current.get(s.code().toLowerCase(Locale.ROOT));
                if (now == null || now != s.stock()) inventory.setStock(saved.slug(), s.code(), s.stock(), "Product editor");
            }
        } catch (RuntimeException e) {
            log.warn("Product {} saved but its stock could not be written to dm-inventory-app-service: {}", saved.slug(), e.toString());
        }
    }
}
