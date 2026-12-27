package com.dailymarket.catalog.service;

import com.dailymarket.catalog.client.PricingClient;
import com.dailymarket.catalog.config.CatalogProperties;
import com.dailymarket.catalog.dto.AdminProduct;
import com.dailymarket.catalog.dto.AdminProductQuery;
import com.dailymarket.catalog.dto.AdminProductRow;
import com.dailymarket.catalog.dto.AdminProductsPage;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.web.PageQuery;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;
import org.springframework.stereotype.Service;

/**
 * admin.products.list (frontend admin-catalog mock): the products table with its filters, sorts and counts, and
 * {@code ?ids=<slug>&detail=true} for the editor. Not transactional: the catalogue data is read first, then stock
 * (dm-inventory-app-service) and live promotions (dm-pricing-app-service) are added. The table filters in memory over the whole
 * catalogue (stock and promotions aren't in this database); fine for a grocery catalogue of a few thousand items.
 */
@Service
public class AdminProductQueryService {

    /** sort=field,dir: name | price | stock | createdAt | category | added (admin-added first). */
    static final Map<String, Comparator<AdminProductRow>> SORTS = Map.of(
            "name", Comparator.comparing(AdminProductRow::name, String.CASE_INSENSITIVE_ORDER),
            "price", Comparator.comparing(r -> r.price() == null ? BigDecimal.ZERO : r.price()),
            "stock", Comparator.comparingInt(AdminProductRow::stock),
            "createdAt", Comparator.comparing(r -> r.createdAt() == null ? "" : r.createdAt().toString()),
            "category", Comparator.comparing(AdminProductRow::category),
            "added", Comparator.comparingInt(r -> r.builtIn() ? 1 : 0));

    private final ProductAdminService admin;
    private final StockService stock;
    private final PricingClient pricing;
    private final CatalogProperties props;

    public AdminProductQueryService(ProductAdminService admin, StockService stock, PricingClient pricing, CatalogProperties props) {
        this.admin = admin;
        this.stock = stock;
        this.pricing = pricing;
        this.props = props;
    }

    public AdminProductsPage<AdminProductRow> list(AdminProductQuery f, PageQuery page) {
        int low = f.lowThreshold() != null && f.lowThreshold() >= 0 ? f.lowThreshold() : props.lowStockThreshold();
        List<ProductAdminService.RowData> all = admin.rows();
        List<ProductAdminService.RowData> list = new ArrayList<>(all);
        String q = f.q() == null ? "" : f.q().trim().toLowerCase(Locale.ROOT);
        if (!q.isEmpty()) {
            String[] words = q.split("\\s+");
            list.removeIf(r -> !java.util.Arrays.stream(words).allMatch(r.searchText()::contains));
        }
        if (notBlank(f.category())) list.removeIf(r -> !r.category().equalsIgnoreCase(f.category().trim()));
        if (notBlank(f.category()) && notBlank(f.subcategory())) list.removeIf(r -> !r.subcategory().equalsIgnoreCase(f.subcategory().trim()));
        if (notBlank(f.status())) list.removeIf(r -> !r.status().equals(f.status().trim()));
        if (notBlank(f.source())) {
            String s = f.source().trim();
            if (!List.of("demo", "edited", "added").contains(s)) throw ApiException.validation("source", "source is one of: demo, edited, added");
            list.removeIf(r -> !r.source().equals(s));
        }
        String flag = notBlank(f.flag()) ? f.flag().trim() : null;
        if (flag != null && !List.of("deal", "new", "nophoto", "options", "promo").contains(flag)) {
            throw ApiException.validation("flag", "flag is one of: deal, new, nophoto, options, promo");
        }
        if ("deal".equals(flag)) list.removeIf(r -> r.compareAt() == null);
        if ("new".equals(flag)) list.removeIf(r -> !r.isNew());
        if ("nophoto".equals(flag)) list.removeIf(ProductAdminService.RowData::hasPhoto);
        if ("options".equals(flag)) list.removeIf(r -> !r.hasOptions());
        List<PricingClient.LivePromotion> promos = pricing.livePromotions();
        Predicate<ProductAdminService.RowData> onPromo = r -> promos.stream().anyMatch(x -> x.covers(r.id(), r.category()));
        if ("promo".equals(flag)) list.removeIf(onPromo.negate());

        String stockFilter = notBlank(f.stock()) ? f.stock().trim() : null;
        if (stockFilter != null && !List.of("in", "low", "out").contains(stockFilter)) throw ApiException.validation("stock", "stock is one of: in, low, out");
        String[] sortParts = (page.sort() == null || page.sort().isBlank() ? "name,asc" : page.sort()).split(",");
        Comparator<AdminProductRow> cmp = SORTS.get(sortParts[0].trim());
        boolean needAllStock = stockFilter != null || "stock".equals(sortParts[0].trim());

        // stock for every candidate only when it filters or sorts; otherwise just for the page shown
        Map<Long, StockService.Stock> stocks = needAllStock ? stockOf(list) : Map.of();
        if (stockFilter != null) {
            list.removeIf(r -> {
                StockService.Stock s = stocks.getOrDefault(r.pk(), StockService.Stock.UNKNOWN);
                int total = s.total(r.weighed());
                int max = s.max();
                return switch (stockFilter) {
                    case "in" -> total <= 0;
                    case "low" -> !(max > 0 && max <= low);
                    default -> total != 0;
                };
            });
        }
        List<AdminProductRow> rows = new ArrayList<>(list.stream().map(r -> row(r, stocks.get(r.pk()), onPromo.test(r))).toList());
        if (cmp != null) rows.sort(sortParts.length > 1 && "desc".equalsIgnoreCase(sortParts[1].trim()) ? cmp.reversed() : cmp);

        int p = page.pageOrDefault();
        int size = page.pageSizeOrDefault();
        int from = Math.min(rows.size(), (p - 1) * size);
        List<AdminProductRow> slice = new ArrayList<>(rows.subList(from, Math.min(rows.size(), from + size)));
        if (!needAllStock && !slice.isEmpty()) {
            Map<String, ProductAdminService.RowData> bySlug = new HashMap<>();
            list.forEach(r -> bySlug.put(r.id(), r));
            List<ProductAdminService.RowData> shown = slice.stream().map(r -> bySlug.get(r.id())).toList();
            Map<Long, StockService.Stock> pageStock = stockOf(shown);
            slice.replaceAll(r -> {
                ProductAdminService.RowData d = bySlug.get(r.id());
                return row(d, pageStock.get(d.pk()), r.onPromotion());
            });
        }
        long added = all.stream().filter(r -> !r.builtIn()).count();
        return new AdminProductsPage<>(slice, new AdminProductsPage.Meta(p, size, rows.size(), (long) rows.size(),
                (long) all.size(), added, low));
    }

    /** {@code ?ids=a,b&detail=true}: the editor's products with stock per size. */
    public AdminProductsPage<AdminProduct> details(List<String> slugs, PageQuery page) {
        List<AdminProduct> list = admin.details(slugs);
        int p = page.pageOrDefault();
        int size = page.pageSizeOrDefault();
        int from = Math.min(list.size(), (p - 1) * size);
        List<AdminProduct> slice = list.subList(from, Math.min(list.size(), from + size));
        List<AdminProduct> withStock = withStock(slice);
        return new AdminProductsPage<>(withStock, new AdminProductsPage.Meta(p, size, list.size(), null, null, null, null));
    }

    /** Adds inventory stock (units per size) to editor products. */
    public List<AdminProduct> withStock(List<AdminProduct> products) {
        if (products.isEmpty()) return products;
        List<StockService.Size> sizes = admin.sizes(products.stream().map(AdminProduct::id).toList());
        Map<Long, StockService.Stock> stocks = stock.stock(sizes);
        // product pk → size code → units
        Map<Long, Map<String, Integer>> byCode = new HashMap<>();
        for (StockService.Size s : sizes) {
            Integer n = stocks.getOrDefault(s.productId(), StockService.Stock.UNKNOWN).of(s.variantId());
            byCode.computeIfAbsent(s.productId(), k -> new HashMap<>()).put(s.code().toLowerCase(Locale.ROOT), n == null ? 0 : n);
        }
        Map<String, Long> pkBySlug = admin.pks(products.stream().map(AdminProduct::id).toList());
        return products.stream().map(p -> {
            Long pk = pkBySlug.get(p.id().toLowerCase(Locale.ROOT));
            Map<String, Integer> codes = pk == null ? Map.of() : byCode.getOrDefault(pk, Map.of());
            return p.toBuilder()
                    .variants(p.variants().stream().map(v -> new AdminProduct.Variant(v.id(), v.label(), v.grams(), v.price(),
                            v.compareAt(), codes.getOrDefault(v.id().toLowerCase(Locale.ROOT), 0), v.active())).toList())
                    .weightPoints(p.weightPoints() == null ? null : p.weightPoints().stream()
                            .map(w -> new AdminProduct.WeightPoint(w.id(), w.g(), w.price(), codes.getOrDefault(w.id().toLowerCase(Locale.ROOT), 0))).toList())
                    .build();
        }).toList();
    }

    private Map<Long, StockService.Stock> stockOf(Collection<ProductAdminService.RowData> rows) {
        return stock.stock(rows.stream().flatMap(r -> r.sizes().stream()).toList());
    }

    private static AdminProductRow row(ProductAdminService.RowData r, StockService.Stock s, boolean onPromotion) {
        StockService.Stock st = s == null ? StockService.Stock.UNKNOWN : s;
        return AdminProductRow.builder()
                .id(r.id()).name(r.name()).category(r.category()).subcategory(r.subcategory()).image(r.image()).emoji(r.emoji())
                .price(r.price()).priceMax(r.priceMax()).compareAt(r.compareAt()).variants(r.variants())
                .stock(st.total(r.weighed())).soldByWeight(r.weighed()).status(r.status()).isNew(r.isNew())
                .hasOptions(r.hasOptions()).hasPhoto(r.hasPhoto()).onPromotion(onPromotion).builtIn(r.builtIn())
                .source(r.source()).createdAt(r.createdAt())
                .build();
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }
}
