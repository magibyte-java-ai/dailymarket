package com.dailymarket.catalog.service;

import com.dailymarket.catalog.client.InventoryClient;
import com.dailymarket.catalog.client.ReviewClient;
import com.dailymarket.catalog.config.CatalogProperties;
import com.dailymarket.catalog.dto.PageResult;
import com.dailymarket.catalog.dto.ProductDetail;
import com.dailymarket.catalog.dto.ProductFilter;
import com.dailymarket.catalog.dto.ProductNode;
import com.dailymarket.catalog.dto.ProductSummary;
import com.dailymarket.catalog.dto.ReviewSummary;
import com.dailymarket.catalog.dto.Suggestions;
import com.dailymarket.catalog.dto.VariantView;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * Storefront REST reads. Deliberately not transactional: the database work happens in {@link ProductReadService}
 * (short read-only transactions); ratings (dm-review-app-service) and stock (dm-inventory-app-service) are fetched afterwards, so
 * no connection is held during remote calls. Both degrade gracefully.
 */
@Service
public class StorefrontService {

    private final ProductReadService read;
    private final ReviewClient reviews;
    private final StockService stock;
    private final CatalogProperties props;
    private final InventoryClient inventory;

    public StorefrontService(ProductReadService read, ReviewClient reviews, StockService stock, CatalogProperties props,
                             InventoryClient inventory) {
        this.read = read;
        this.reviews = reviews;
        this.stock = stock;
        this.props = props;
        this.inventory = inventory;
    }

    /**
     * catalog.products. Plain listings are paged in SQL; {@code inStock} (stock is in dm-inventory-app-service) and
     * {@code ids} lists (their own order) are filtered over the matching ids, then paged.
     */
    public PageResult<ProductSummary> products(ProductFilter filter, Integer page, Integer pageSize, String lang) {
        return withRatings(nodes(filter, page, pageSize, lang));
    }

    /** Product nodes with inStock from inventory (also used by GraphQL). */
    public PageResult<ProductNode> nodes(ProductFilter filter, Integer page, Integer pageSize, String lang) {
        ProductFilter f = filter == null ? ProductFilter.none() : filter;
        boolean inStockOnly = Boolean.TRUE.equals(f.inStock());
        boolean byIds = f.ids() != null && !f.ids().isEmpty();
        if (!inStockOnly && !byIds) return withStock(read.list(f, page, pageSize, lang));
        List<Long> ids = read.listIds(f);
        if (inStockOnly) {
            Map<Long, StockService.Stock> s = stock.stock(read.sizes(ids));
            ids = ids.stream().filter(id -> s.getOrDefault(id, StockService.Stock.UNKNOWN).inStock(true)).toList();
        }
        return withStock(read.page(ids, page, pageSize, lang));
    }

    /** catalog.search with the frontend's optional sort. */
    public PageResult<ProductSummary> search(String q, String sort, Integer page, Integer pageSize, String lang) {
        return withRatings(searchNodes(q, sort, page, pageSize, lang));
    }

    public PageResult<ProductNode> searchNodes(String q, String sort, Integer page, Integer pageSize, String lang) {
        return withStock(read.page(read.searchIds(q, sort), page, pageSize, lang));
    }

    /** catalog.product for a logged-in customer: adds whether they asked for a back-in-stock alert. */
    public ProductDetail product(String slug, String lang, Long customerId) {
        ProductDetail d = product(slug, lang);
        if (customerId == null) return d;
        Long pk = read.bySlug(slug, lang, true).pk();
        Boolean alert = inventory.stockAlert(customerId, pk);
        return d.toBuilder().stockAlert(alert != null && alert).build();
    }

    /** catalog.product: active products only. */
    public ProductDetail product(String slug, String lang) {
        ProductNode n = read.bySlug(slug, lang, true);
        List<Long> ids = List.of(n.pk());
        StockService.Stock st = stock.stock(read.sizes(ids)).getOrDefault(n.pk(), StockService.Stock.UNKNOWN);
        ReviewSummary rs = summaries(ids).getOrDefault(n.pk(), ReviewSummary.empty(n.pk()));
        ProductReadService.ImageSet images = read.images(ids, lang).getOrDefault(n.pk(), ProductReadService.ImageSet.EMPTY);
        List<VariantView> variants = read.variants(ids).getOrDefault(n.pk(), List.of()).stream()
                .map(v -> v.withStock(st.of(v.pk()))).toList();
        return ProductDetail.builder()
                .id(n.id()).name(n.name()).category(n.category()).subcategory(n.subcategory()).image(n.image())
                .emoji(n.emoji()).tint(n.tint())
                .price(n.price()).compareAt(n.compareAt()).unitLabel(n.unitLabel()).pricePer100g(n.pricePer100g())
                .inStock(st.inStock(n.inStock())).isNew(n.isNew()).rating(rs.averageRating()).reviewCount(rs.reviewCount())
                .hasOptions(n.hasOptions())
                .description(n.description())
                .images(images.urls())
                .cutImages(images.cutImages())
                .tags(read.tags(ids).getOrDefault(n.pk(), List.of()))
                .specs(n.specs())
                .info(new ProductDetail.Info(n.nutrition(), n.served(), n.storage()))
                .variants(variants)
                .optionGroups(read.optionGroups(ids, lang).getOrDefault(n.pk(), List.of()))
                .vendorId(n.vendorId())
                .soldByWeight(n.soldByWeight())
                .build();
    }

    /**
     * catalog.suggestions (frontend Suggestions): search terms and product names containing the text (max 8),
     * the popular searches, and no recent ones (kept per shopper on the client; responses are cached publicly).
     */
    public Suggestions suggestions(String q, String lang) {
        String v = q == null ? "" : q.trim().toLowerCase(Locale.ROOT);
        List<String> terms = List.of();
        if (!v.isEmpty()) {
            Set<String> pool = new LinkedHashSet<>();
            props.searchTerms().stream().filter(t -> t.toLowerCase(Locale.ROOT).contains(v)).forEach(pool::add);
            pool.addAll(read.suggestionTerms(q, lang));
            terms = pool.stream().limit(8).toList();
        }
        return new Suggestions(terms, List.of(), props.popularSearches());
    }

    private PageResult<ProductNode> withStock(PageResult<ProductNode> page) {
        if (page.items().isEmpty()) return page;
        Map<Long, StockService.Stock> s = stock.stock(read.sizes(page.items().stream().map(ProductNode::pk).toList()));
        return page.map(n -> n.toBuilder().inStock(s.getOrDefault(n.pk(), StockService.Stock.UNKNOWN).inStock(n.inStock())).build());
    }

    private PageResult<ProductSummary> withRatings(PageResult<ProductNode> page) {
        Map<Long, ReviewSummary> ratings = summaries(page.items().stream().map(ProductNode::pk).toList());
        return page.map(n -> toSummary(n, ratings.get(n.pk())));
    }

    private Map<Long, ReviewSummary> summaries(List<Long> ids) {
        if (ids.isEmpty()) return Map.of();
        return reviews.summaries(ids).stream()
                .filter(s -> s.productId() != null)
                .collect(Collectors.toMap(ReviewSummary::productId, Function.identity(), (a, b) -> a));
    }

    public static ProductSummary toSummary(ProductNode n, ReviewSummary rs) {
        return ProductSummary.builder()
                .id(n.id()).name(n.name()).category(n.category()).subcategory(n.subcategory()).image(n.image())
                .emoji(n.emoji()).tint(n.tint())
                .price(n.price()).compareAt(n.compareAt()).unitLabel(n.unitLabel()).pricePer100g(n.pricePer100g())
                .inStock(n.inStock()).isNew(n.isNew())
                .rating(rs == null ? null : rs.averageRating())
                .reviewCount(rs == null ? 0 : rs.reviewCount())
                .hasOptions(n.hasOptions())
                .build();
    }

    static List<String> splitIds(List<String> raw) {
        List<String> out = new ArrayList<>();
        if (raw != null) for (String r : raw) for (String s : r.split(",")) if (!s.isBlank()) out.add(s.trim());
        return out;
    }
}
