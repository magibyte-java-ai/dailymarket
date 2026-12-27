package com.dailymarket.inventory.service;

import com.dailymarket.inventory.client.CatalogClient.Product;
import com.dailymarket.inventory.client.CatalogClient.Variant;
import com.dailymarket.inventory.config.InventoryProperties;
import com.dailymarket.inventory.domain.StockAvailability;
import com.dailymarket.inventory.domain.StockLevel;
import com.dailymarket.inventory.domain.StockUnit;
import com.dailymarket.inventory.domain.Store;
import com.dailymarket.inventory.dto.InventoryDtos.AdminInventoryRow;
import com.dailymarket.inventory.dto.InventoryDtos.Counts;
import com.dailymarket.inventory.dto.InventoryDtos.InventoryPage;
import com.dailymarket.inventory.dto.InventoryDtos.InventoryUpdateRequest;
import com.dailymarket.inventory.dto.InventoryDtos.InventoryUpdateResult;
import com.dailymarket.inventory.dto.InventoryDtos.VariantStock;
import com.dailymarket.inventory.repository.InventorySettingsRepository;
import com.dailymarket.inventory.repository.StockAvailabilityRepository;
import com.dailymarket.inventory.repository.StockCommands;
import com.dailymarket.inventory.repository.StockCommands.ProductTotals;
import com.dailymarket.inventory.repository.StockLevelRepository;
import com.dailymarket.inventory.repository.StoreRepository;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.persistence.audit.AdminAudit;
import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.platform.web.PageQuery;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** admin.inventory.list / admin.inventory.update (contract: frontend admin-catalog.ts inventory handlers). */
@Service
public class AdminInventoryService {

    private static final Map<String, String> SORTABLE = Map.of("productId", "productId", "stock", "stock", "waiting", "waiting", "name", "name");
    private static final Set<String> SHOW = Set.of("low", "out", "waiting");

    private final StockCommands commands;
    private final StockAvailabilityRepository view;
    private final StockLevelRepository levels;
    private final StoreRepository stores;
    private final InventorySettingsRepository settings;
    private final ProductCatalog catalog;
    private final StockChangePublisher publisher;
    private final AdminAudit audit;
    private final InventoryProperties props;

    public AdminInventoryService(StockCommands commands, StockAvailabilityRepository view, StockLevelRepository levels,
                                 StoreRepository stores, InventorySettingsRepository settings, ProductCatalog catalog,
                                 StockChangePublisher publisher, AdminAudit audit, InventoryProperties props) {
        this.commands = commands;
        this.view = view;
        this.levels = levels;
        this.stores = stores;
        this.settings = settings;
        this.catalog = catalog;
        this.publisher = publisher;
        this.audit = audit;
        this.props = props;
    }

    /**
     * One row per stocked product (all stores). Filters: show=low|out|waiting, q (name, slug or id), category (slug);
     * sort stock|name|waiting|productId; lowThreshold overrides the configured low-stock threshold for this view.
     * meta.counts are over every product (the stat cards), not the filtered list.
     */
    @Transactional(readOnly = true)
    public InventoryPage list(PageQuery page, String show, String q, String category, Integer lowThresholdParam) {
        if (show != null && !show.isBlank() && !SHOW.contains(show)) throw ApiException.validation("show", "Use low, out or waiting");
        if (lowThresholdParam != null && lowThresholdParam < 0) throw ApiException.validation("lowThreshold", "Use 0 or more");
        int low = lowThresholdParam != null ? lowThresholdParam : settings.current().getLowStockThreshold();
        Sort sort = page.toSort(SORTABLE, Sort.by("productId"));

        List<ProductTotals> totals = commands.productTotals(null);
        List<Long> ids = totals.stream().map(ProductTotals::productId).toList();
        Map<Long, Product> products = catalog.byIdsOrEmpty(ids);
        Map<Long, List<StockAvailability>> rows = ids.isEmpty() ? Map.of()
                : view.findByProductIdIn(ids).stream().collect(Collectors.groupingBy(StockAvailability::getProductId));
        List<AdminInventoryRow> all = totals.stream()
                .map(t -> row(t, products.get(t.productId()), rows.getOrDefault(t.productId(), List.of()), low))
                .toList();

        Counts counts = new Counts(all.size(), all.stream().filter(AdminInventoryRow::lowStock).count(),
                all.stream().filter(r -> r.stock() == 0).count(), all.stream().filter(r -> r.waiting() > 0).count());

        String needle = q == null || q.isBlank() ? null : q.trim().toLowerCase();
        List<AdminInventoryRow> list = new ArrayList<>(all.stream()
                .filter(r -> show == null || show.isBlank()
                        || ("low".equals(show) && r.lowStock()) || ("out".equals(show) && r.stock() == 0)
                        || ("waiting".equals(show) && r.waiting() > 0))
                .filter(r -> needle == null || String.valueOf(r.id()).equals(needle)
                        || r.productId().toLowerCase().contains(needle)
                        || (r.name() != null && r.name().toLowerCase().contains(needle)))
                .filter(r -> category == null || category.isBlank() || category.equals(r.category()))
                .toList());
        list.sort(comparator(sort));

        int from = (int) Math.min(page.offset(), list.size());
        int to = Math.min(from + page.pageSizeOrDefault(), list.size());
        return new InventoryPage(List.copyOf(list.subList(from, to)),
                new InventoryPage.Meta(page.pageOrDefault(), page.pageSizeOrDefault(), list.size(), low, counts));
    }

    private static Comparator<AdminInventoryRow> comparator(Sort sort) {
        Comparator<AdminInventoryRow> c = null;
        for (Sort.Order o : sort) {
            Comparator<AdminInventoryRow> next = switch (o.getProperty()) {
                case "stock" -> Comparator.comparingInt(AdminInventoryRow::stock);
                case "waiting" -> Comparator.comparingLong(AdminInventoryRow::waiting);
                case "name" -> Comparator.comparing(r -> r.name() == null ? "~" + r.productId() : r.name().toLowerCase());
                default -> Comparator.comparingLong(r -> r.id() == null ? Long.MAX_VALUE : r.id());
            };
            if (o.isDescending()) next = next.reversed();
            c = c == null ? next : c.thenComparing(next);
        }
        Comparator<AdminInventoryRow> byId = Comparator.comparingLong(r -> r.id() == null ? Long.MAX_VALUE : r.id());
        return c == null ? byId : c.thenComparing(byId);
    }

    /** Sizes and their stock: packs sum their levels; weighed sizes share the grams pool (packs of that weight). */
    static List<VariantStock> variantStocks(Product p, List<StockAvailability> rows) {
        List<Variant> variants = p == null || p.variants() == null ? List.of() : p.variants();
        int pool = rows.stream().filter(r -> r.getVariantId() == null).mapToInt(r -> Math.max(0, nz(r.getAvailableQuantity()))).sum();
        Map<Long, Integer> byVariant = new LinkedHashMap<>();
        for (StockAvailability r : rows) {
            if (r.getVariantId() != null) byVariant.merge(r.getVariantId(), Math.max(0, nz(r.getAvailableQuantity())), Integer::sum);
        }
        boolean weighed = p != null && p.weighed() || (variants.isEmpty() && byVariant.isEmpty());
        List<VariantStock> out = new ArrayList<>();
        if (variants.isEmpty()) {
            if (weighed) out.add(new VariantStock("all", "All weights (grams)", pool, true));
            byVariant.forEach((vid, n) -> out.add(new VariantStock(String.valueOf(vid), null, n, true)));
            return out;
        }
        for (Variant v : variants) {
            int n;
            if (p.weighed()) n = v.grams() != null && v.grams() > 0 ? pool / v.grams() : pool;
            else n = byVariant.getOrDefault(v.variantId(), 0);
            out.add(new VariantStock(v.code(), v.label(), n, true));
        }
        return out;
    }

    static AdminInventoryRow row(ProductTotals t, Product p, List<StockAvailability> rows, int lowThreshold) {
        List<VariantStock> variants = variantStocks(p, rows);
        int stock = variants.stream().mapToInt(VariantStock::stock).max().orElse(Math.max(0, t.available()));
        return AdminInventoryRow.builder()
                .productId(p != null && p.slug() != null ? p.slug() : String.valueOf(t.productId()))
                .id(t.productId()).name(p == null ? null : p.name()).image(p == null ? null : p.image())
                .category(p == null ? null : p.categorySlug())
                .soldByWeight(p != null && p.soldByWeight() != null ? p.weighed() : t.weighed())
                .stock(stock).lowStock(stock > 0 && stock <= lowThreshold).waiting(t.waiting())
                .variants(variants)
                .unit(t.weighed() ? "gram" : "each").available(Math.max(0, t.available())).onHand(t.onHand()).reserved(t.reserved())
                .build();
    }

    /** A stock level to change and the units the request's number is counted in (grams per pack for weighed sizes). */
    record Target(Long variantId, String code, int unitFactor) {}

    /**
     * Set the units available (prototype setStock: one size or "all"; a product coming back in stock notifies the
     * "Notify me" shoppers), or adjust on-hand by a delta, and/or set the level's low-stock threshold.
     */
    @Transactional
    public InventoryUpdateResult update(String slug, InventoryUpdateRequest req, CurrentUser user) {
        if (req.stock() != null && req.adjust() != null) throw ApiException.validation("stock", "Send stock or adjust, not both");
        if (req.stock() == null && req.adjust() == null && req.lowStockThreshold() == null) {
            throw ApiException.validation("stock", "Enter a whole number.");
        }
        if (req.adjust() != null && req.adjust() == 0) throw ApiException.validation("adjust", "Adjust by a non-zero amount");
        Product p = catalog.requireBySlug(slug);
        List<Target> targets = targets(p, req.variantId());
        Store store = req.store() != null && !req.store().isBlank()
                ? stores.findByCode(req.store()).orElseThrow(() -> ApiException.validation("store", "Unknown store " + req.store()))
                : stores.findByCode(props.defaultStore()).or(stores::findFirstByActiveTrueOrderByIdAsc)
                        .orElseThrow(() -> ApiException.businessRule("NO_STORE", "No store is set up"));

        StockChangePublisher.Before before = publisher.before(List.of(p.productId()));
        List<String> changes = new ArrayList<>();
        for (Target target : targets) {
            StockLevel level = (target.variantId() == null ? levels.lockPool(store.getId(), p.productId())
                    : levels.lockItem(store.getId(), p.productId(), target.variantId()))
                    .orElseGet(() -> {
                        StockLevel n = new StockLevel();
                        n.setStoreId(store.getId());
                        n.setProductId(p.productId());
                        n.setVariantId(target.variantId());
                        n.setUnit(target.variantId() == null ? StockUnit.GRAM : StockUnit.EACH);
                        return levels.saveAndFlush(n);
                    });
            int onHand = level.getOnHandQuantity();
            int reserved = level.getReservedQuantity();
            int delta = req.stock() != null ? Math.max(0, req.stock()) * target.unitFactor() + reserved - onHand
                    : req.adjust() != null ? req.adjust() : 0;
            int after = onHand;
            if (delta != 0) {
                Integer res = commands.addOnHand(level.getId(), delta);
                if (res == null) {
                    throw ApiException.businessRule("BELOW_RESERVED", "Stock can't go below " + reserved + " (reserved for open orders).");
                }
                after = res;
                if (level.getBucketCount() != null && level.getBucketCount() > 1) {
                    var buckets = commands.lockBuckets(level.getId());
                    List<Integer> spread = StockCommands.redistribute(buckets, after);
                    for (int i = 0; i < buckets.size(); i++) commands.setBucketOnHand(level.getId(), buckets.get(i).number(), spread.get(i));
                }
                String reason = req.movementReason() != null ? req.movementReason()
                        : req.stock() != null ? "count" : delta > 0 ? "receive" : "adjust";
                commands.movement(level.getId(), delta, after, reason, req.reason(), req.reference(), user.userId());
            }
            if (req.lowStockThreshold() != null) commands.setLowThreshold(level.getId(), req.lowStockThreshold());
            changes.add(target.code() + " " + onHand + " → " + after);
        }

        int sent = publisher.after(List.of(p.productId()), before, Map.of(p.productId(), p));
        String variantCode = targets.size() == 1 ? targets.get(0).code() : "all";
        int stock = productStock(p);
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("store", store.getCode());
        details.put("variant", variantCode);
        details.put("changes", changes);
        if (req.stock() != null) details.put("stock", req.stock());
        if (req.reason() != null) details.put("reason", req.reason());
        if (req.lowStockThreshold() != null) details.put("lowStockThreshold", req.lowStockThreshold());
        details.put("alertsSent", sent);
        String note = req.reason() != null && !req.reason().isBlank() ? ". " + req.reason().trim() : "";
        audit.record("inventory.update", "product", p.slug() != null ? p.slug() : p.productId(),
                "Stock updated: " + (p.name() != null ? p.name() : slug) + ("all".equals(variantCode) ? "" : " (" + variantCode + ")")
                        + (req.stock() != null ? " → " + req.stock() : "") + note, details);
        return new InventoryUpdateResult(p.slug() != null ? p.slug() : slug, stock, sent, variantCode, store.getCode());
    }

    private int productStock(Product p) {
        List<StockAvailability> rows = view.findByProductIdIn(List.of(p.productId()));
        return variantStocks(p, rows).stream().mapToInt(VariantStock::stock).max()
                .orElse(rows.stream().mapToInt(r -> Math.max(0, nz(r.getAvailableQuantity()))).sum());
    }

    /**
     * The levels a request changes. Weighed products have one grams pool: the number is packs of the chosen size's
     * weight (the smallest size for "all"). Packs: one size, or every size for "all" / absent. Unknown size: 404.
     */
    static List<Target> targets(Product p, String requested) {
        List<Variant> variants = p.variants() == null ? List.of() : p.variants();
        boolean all = requested == null || requested.isBlank() || requested.equalsIgnoreCase("all");
        if (!p.weighed() && variants.isEmpty() && !all && requested.chars().allMatch(Character::isDigit)) {
            // catalog unknown/unavailable: a numeric size is taken as the catalog variant id
            return List.of(new Target(Long.parseLong(requested), requested, 1));
        }
        boolean weighed = p.weighed() || (p.soldByWeight() == null && variants.isEmpty());
        if (weighed) {
            Variant v = all ? variants.stream().filter(x -> x.grams() != null && x.grams() > 0)
                    .min(Comparator.comparingInt(Variant::grams)).orElse(null)
                    : find(variants, requested);
            if (!all && v == null) throw ApiException.notFound("Size", requested);
            int factor = v == null || v.grams() == null || v.grams() <= 0 ? 1 : v.grams();
            return List.of(new Target(null, all ? "all" : v.code(), factor));
        }
        if (all) {
            if (variants.isEmpty()) throw ApiException.notFound("Size", "all");
            return variants.stream().filter(v -> v.variantId() != null).map(v -> new Target(v.variantId(), v.code(), 1)).toList();
        }
        Variant v = find(variants, requested);
        if (v != null && v.variantId() != null) return List.of(new Target(v.variantId(), v.code(), 1));
        if (variants.isEmpty() && requested.chars().allMatch(Character::isDigit)) {
            return List.of(new Target(Long.parseLong(requested), requested, 1));
        }
        throw ApiException.notFound("Size", requested);
    }

    private static Variant find(List<Variant> variants, String requested) {
        return variants.stream().filter(v -> requested.equals(v.code()) || requested.equals(String.valueOf(v.variantId())))
                .findFirst().orElse(null);
    }

    private static int nz(Integer v) {
        return v == null ? 0 : v;
    }
}
