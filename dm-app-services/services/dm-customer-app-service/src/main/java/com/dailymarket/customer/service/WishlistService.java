package com.dailymarket.customer.service;

import com.dailymarket.customer.client.CatalogClient;
import com.dailymarket.customer.client.CatalogClient.ProductSnapshot;
import com.dailymarket.customer.client.CatalogClient.Variant;
import com.dailymarket.customer.domain.WishlistItem;
import com.dailymarket.customer.dto.AccountDtos.ProductSummary;
import com.dailymarket.customer.dto.AccountDtos.WishlistToggleResponse;
import com.dailymarket.customer.repository.WishlistItemRepository;
import com.dailymarket.platform.error.ApiException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Saved products. The wishlist stores catalog product ids; the API speaks product slugs, so dm-catalog-app-service's
 * internal snapshot endpoints translate both ways. Products catalog no longer knows are left out of the list.
 */
@Service
public class WishlistService {

    private final WishlistItemRepository items;
    private final ProfileLookup lookup;
    private final CatalogClient catalog;

    public WishlistService(WishlistItemRepository items, ProfileLookup lookup, CatalogClient catalog) {
        this.items = items;
        this.lookup = lookup;
        this.catalog = catalog;
    }

    @Transactional(readOnly = true)
    public List<ProductSummary> list(Long customerId) {
        lookup.active(customerId);
        List<WishlistItem> saved = items.findByCustomerIdOrderByCreatedAtAsc(customerId);   // in the order they were saved
        if (saved.isEmpty()) return List.of();
        Map<Long, ProductSnapshot> byId = catalog.byIds(saved.stream().map(WishlistItem::getProductId).toList()).stream()
                .collect(Collectors.toMap(ProductSnapshot::productId, Function.identity(), (a, b) -> a));
        return saved.stream()
                .map(i -> {
                    ProductSnapshot p = byId.get(i.getProductId());
                    // products catalog no longer sells (unknown or inactive) are left out, like the storefront
                    return p == null || Boolean.FALSE.equals(p.active()) ? null : toSummary(p, i);
                })
                .filter(Objects::nonNull)
                .toList();
    }

    @Transactional
    public WishlistToggleResponse toggle(Long customerId, String slug, Boolean requested) {
        lookup.active(customerId);
        ProductSnapshot p = catalog.bySlugs(List.of(slug)).stream().filter(s -> slug.equalsIgnoreCase(s.slug())).findFirst()
                .orElseThrow(() -> ApiException.notFound("product", slug));
        WishlistItem.Key key = new WishlistItem.Key(customerId, p.productId());
        boolean saved = requested != null ? requested : !items.existsById(key);   // no "saved" in the body: toggle
        if (saved) {
            if (!items.existsById(key)) items.save(new WishlistItem(customerId, p.productId()));
        } else {
            items.deleteById(key);
        }
        return new WishlistToggleResponse(p.slug(), saved);
    }

    static ProductSummary toSummary(ProductSnapshot p, WishlistItem item) {
        Variant v = p.variants() == null || p.variants().isEmpty() ? null : p.variants().get(0);
        BigDecimal per100 = v == null || v.grams() == null || v.grams() <= 0 || v.price() == null ? null
                : v.price().multiply(BigDecimal.valueOf(100)).divide(BigDecimal.valueOf(v.grams()), 2, RoundingMode.HALF_UP);
        return ProductSummary.builder()
                .id(p.slug())
                .name(p.name())
                .category(p.categorySlug())
                .subcategory(p.subcategorySlug())
                .image(p.image())
                .price(v == null ? null : v.price())
                .compareAt(v == null ? null : v.compareAt())
                .unitLabel(v == null ? null : v.label())
                .pricePer100g(per100)
                .inStock(!Boolean.FALSE.equals(p.active()))
                .hasOptions(p.optionGroups() != null && !p.optionGroups().isEmpty())
                .savedAt(item.getCreatedAt())
                .build();
    }
}
