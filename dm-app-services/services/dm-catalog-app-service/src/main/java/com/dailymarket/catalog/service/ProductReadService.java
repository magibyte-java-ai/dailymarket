package com.dailymarket.catalog.service;

import com.dailymarket.catalog.config.Lang;
import com.dailymarket.catalog.config.MediaProperties;
import com.dailymarket.catalog.domain.Product;
import com.dailymarket.catalog.domain.ProductCard;
import com.dailymarket.catalog.domain.ProductImage;
import com.dailymarket.catalog.domain.ProductOptionPrice;
import com.dailymarket.catalog.domain.ProductStatus;
import com.dailymarket.catalog.domain.ProductVariant;
import com.dailymarket.catalog.dto.OptionGroupView;
import com.dailymarket.catalog.dto.PageResult;
import com.dailymarket.catalog.dto.ProductFilter;
import com.dailymarket.catalog.dto.ProductNode;
import com.dailymarket.catalog.dto.ProductSnapshot;
import com.dailymarket.catalog.dto.VariantView;
import com.dailymarket.catalog.mapper.CatalogMapper;
import com.dailymarket.catalog.repository.ProductCardRepository;
import com.dailymarket.catalog.repository.ProductImageRepository;
import com.dailymarket.catalog.repository.ProductOptionPriceRepository;
import com.dailymarket.catalog.repository.ProductRepository;
import com.dailymarket.catalog.repository.ProductSearchRepository;
import com.dailymarket.catalog.repository.ProductVariantRepository;
import com.dailymarket.catalog.repository.TranslationRepository;
import com.dailymarket.platform.error.ApiException;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.HashSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Read side of the catalogue: storefront lists, search, product pages, GraphQL batch loads and internal snapshots.
 * Everything is loaded in a constant number of batch queries per request (no N+1), in the caller's language.
 */
@Service
@Transactional(readOnly = true)
public class ProductReadService {

    public static final int MAX_PAGE_SIZE = 100;

    /** Most products a filtered or search result is scanned for (in-stock filter, ids order, search sort). */
    public static final int MAX_SCAN = 2000;

    /**
     * Storefront sort keys (frontend SortId) → view columns. Unknown keys fall back to "best", like the frontend.
     * "best" is the prototype's best match without review counts (ratings live in dm-review-app-service): deals, then new
     * arrivals, then name. Hibernate criteria has no NULLS LAST, so PostgreSQL defaults apply.
     */
    static final Map<String, Sort> SORTS = Map.of(
            "best", Sort.by(Sort.Order.desc("onSale"), Sort.Order.desc("newArrival"), Sort.Order.asc("name")),
            "discount", Sort.by(Sort.Order.desc("onSale"), Sort.Order.desc("compareAtPrice"), Sort.Order.asc("priceFrom")),
            "latest", Sort.by(Sort.Order.desc("newArrival"), Sort.Order.desc("id")),
            "price-asc", Sort.by(Sort.Order.asc("priceFrom"), Sort.Order.asc("id")),
            "price-desc", Sort.by(Sort.Order.desc("priceFrom"), Sort.Order.asc("id")),
            "name", Sort.by(Sort.Order.asc("name")));

    private final ProductRepository products;
    private final ProductCardRepository cards;
    private final ProductVariantRepository variants;
    private final ProductOptionPriceRepository optionPrices;
    private final ProductImageRepository images;
    private final ProductSearchRepository search;
    private final TranslationRepository translations;
    private final MediaProperties media;
    private final CatalogMapper mapper;

    public ProductReadService(ProductRepository products, ProductCardRepository cards, ProductVariantRepository variants,
                              ProductOptionPriceRepository optionPrices, ProductImageRepository images,
                              ProductSearchRepository search, TranslationRepository translations, MediaProperties media,
                              CatalogMapper mapper) {
        this.products = products;
        this.cards = cards;
        this.variants = variants;
        this.optionPrices = optionPrices;
        this.images = images;
        this.search = search;
        this.translations = translations;
        this.media = media;
        this.mapper = mapper;
    }

    // ------------------------------------------------------------------ lists and search

    public static String sortKey(String sort) {
        String k = sort == null || sort.isBlank() ? "best" : sort.trim().toLowerCase(Locale.ROOT).replace('_', '-');
        return SORTS.containsKey(k) ? k : "best";
    }

    static int size(Integer pageSize) {
        return pageSize == null || pageSize < 1 ? 20 : Math.min(pageSize, MAX_PAGE_SIZE);
    }

    /** One page of the listing, sorted and paged in SQL (no in-stock filter, no ids order). */
    public PageResult<ProductNode> list(ProductFilter filter, Integer page, Integer pageSize, String lang) {
        ProductFilter f = filter == null ? ProductFilter.none() : filter;
        int p = page == null || page < 1 ? 1 : page;
        int size = size(pageSize);
        Page<ProductCard> result = cards.findAll(storefrontSpec(f), PageRequest.of(p - 1, size, SORTS.get(sortKey(f.sort()))));
        List<Long> ids = result.getContent().stream().map(ProductCard::getId).toList();
        return new PageResult<>(nodes(ids, lang), p, size, result.getTotalElements());
    }

    /**
     * Every matching product id in display order (up to {@link #MAX_SCAN}), for filters SQL can't apply (stock lives
     * in dm-inventory-app-service) and for {@code ids} lists, which keep their own order unless a sort is given.
     */
    public List<Long> listIds(ProductFilter filter) {
        ProductFilter f = filter == null ? ProductFilter.none() : filter;
        List<ProductCard> found = cards.findAll(storefrontSpec(f), PageRequest.of(0, MAX_SCAN, SORTS.get(sortKey(f.sort())))).getContent();
        if (f.ids() != null && !f.ids().isEmpty() && (f.sort() == null || f.sort().isBlank())) {
            Map<String, Long> bySlug = new HashMap<>();
            found.forEach(c -> bySlug.put(c.getSlug().toLowerCase(Locale.ROOT), c.getId()));
            return f.ids().stream().map(s -> bySlug.get(normalize(s))).filter(Objects::nonNull).distinct().toList();
        }
        return found.stream().map(ProductCard::getId).toList();
    }

    static Specification<ProductCard> storefrontSpec(ProductFilter f) {
        return (root, query, cb) -> {
            List<Predicate> where = new ArrayList<>();
            where.add(cb.equal(root.get("status"), ProductStatus.ACTIVE));
            boolean deals = Boolean.TRUE.equals(f.deals()) || "deals".equalsIgnoreCase(f.category() == null ? "" : f.category().trim());
            if (notBlank(f.category()) && !"deals".equalsIgnoreCase(f.category().trim())) {
                where.add(cb.equal(root.get("categorySlug"), f.category().trim().toLowerCase(Locale.ROOT)));
            }
            if (notBlank(f.subcategory())) where.add(cb.equal(root.get("subcategorySlug"), f.subcategory().trim().toLowerCase(Locale.ROOT)));
            // a product with no size on sale can't be in stock; the real stock check is in StorefrontService
            if (Boolean.TRUE.equals(f.inStock())) where.add(cb.isNotNull(root.get("priceFrom")));
            if (deals) where.add(cb.isTrue(root.get("onSale")));
            if (f.ids() != null && !f.ids().isEmpty()) {
                where.add(cb.lower(root.get("slug").as(String.class)).in(f.ids().stream().map(ProductReadService::normalize).toList()));
            }
            if (notBlank(f.exclude())) where.add(cb.notEqual(cb.lower(root.get("slug").as(String.class)), normalize(f.exclude())));
            if (notBlank(f.tag())) {
                Subquery<Long> sq = query.subquery(Long.class);
                Root<Product> p = sq.from(Product.class);
                Join<Product, Object> t = p.join("tags");
                sq.select(p.get("id")).where(cb.equal(p.get("id"), root.get("id")),
                        cb.equal(cb.lower(t.get("name")), f.tag().trim().toLowerCase(Locale.ROOT)));
                where.add(cb.exists(sq));
            }
            return cb.and(where.toArray(Predicate[]::new));
        };
    }

    /**
     * Search ids, best match first (up to {@link #MAX_SCAN}): every word in the name (any language), description,
     * category, subcategory or tags, or a fuzzy name match. With a sort, the hits are re-ordered by it.
     */
    public List<Long> searchIds(String q, String sort) {
        if (q == null || q.isBlank()) throw ApiException.validation("q", "Type something to search for.");
        if (q.length() > 100) throw ApiException.validation("q", "Search for 100 characters or fewer.");
        List<Long> hits = search.search(q.trim(), MAX_SCAN);
        if (hits.isEmpty() || sort == null || sort.isBlank()) return hits;
        Set<Long> set = new HashSet<>(hits);
        Specification<ProductCard> spec = (root, query, cb) -> root.get("id").in(set);
        return cards.findAll(spec, PageRequest.of(0, MAX_SCAN, SORTS.get(sortKey(sort)))).getContent().stream()
                .map(ProductCard::getId).toList();
    }

    public PageResult<ProductNode> search(String q, Integer page, Integer pageSize, String lang) {
        return page(searchIds(q, null), page, pageSize, lang);
    }

    /** Pages a list of ids already in display order. */
    public PageResult<ProductNode> page(List<Long> ids, Integer page, Integer pageSize, String lang) {
        int p = page == null || page < 1 ? 1 : page;
        int size = size(pageSize);
        int from = Math.min(ids.size(), (p - 1) * size);
        return new PageResult<>(nodes(ids.subList(from, Math.min(ids.size(), from + size)), lang), p, size, ids.size());
    }

    /** Search-as-you-type: product names (before any " | " part) containing the text, in the caller's language. */
    public List<String> suggestionTerms(String q, String lang) {
        if (q == null || q.isBlank()) return List.of();
        return search.suggestions(q.trim(), lang, 20).stream()
                .map(n -> n.split("\\|")[0].trim()).filter(s -> !s.isEmpty()).distinct().toList();
    }

    /** The active sizes of these products, for stock lookups in dm-inventory-app-service. */
    public List<StockService.Size> sizes(Collection<Long> productIds) {
        if (productIds == null || productIds.isEmpty()) return List.of();
        Map<Long, Boolean> weighed = new HashMap<>();
        products.findAllById(productIds).forEach(p -> weighed.put(p.getId(), p.isWeighed()));
        List<StockService.Size> out = new ArrayList<>();
        for (ProductVariant v : variants.findByProductIdInOrderByProductIdAscSortOrderAscIdAsc(productIds)) {
            if (!v.isActive()) continue;
            out.add(new StockService.Size(v.getProductId(), v.getId(), v.getCode(), v.getGrams(), weighed.getOrDefault(v.getProductId(), false)));
        }
        return out;
    }

    // ------------------------------------------------------------------ single product

    /** Product by slug, or 404. The storefront only sees active products; admins see drafts and archived ones too. */
    public ProductNode bySlug(String slug, String lang, boolean activeOnly) {
        Product product = products.findBySlug(normalize(slug))
                .filter(p -> !activeOnly || p.getStatus() == ProductStatus.ACTIVE)
                .orElseThrow(() -> ApiException.notFound("Product", slug));
        return nodes(List.of(product.getId()), lang).getFirst();
    }

    /** Like {@link #activeBySlug} but null instead of 404 (GraphQL returns null for a missing product). */
    public ProductNode findActiveBySlug(String slug, String lang) {
        return products.findBySlug(normalize(slug))
                .filter(p -> p.getStatus() == ProductStatus.ACTIVE)
                .map(p -> nodes(List.of(p.getId()), lang).getFirst())
                .orElse(null);
    }

    // ------------------------------------------------------------------ batch loads

    /** Builds nodes for the given ids, preserving their order; unknown ids are skipped. */
    public List<ProductNode> nodes(List<Long> ids, String lang) {
        if (ids == null || ids.isEmpty()) return List.of();
        Map<Long, Product> byId = products.findAllWithRefs(ids).stream().collect(Collectors.toMap(Product::getId, Function.identity()));
        Map<Long, ProductCard> cardById = cards.findAllById(ids).stream().collect(Collectors.toMap(ProductCard::getId, Function.identity()));
        Map<Long, List<ProductVariant>> activeVariants = activeVariantEntities(ids);
        Map<Long, Map<String, String>> tr = translations.find(TranslationRepository.Table.PRODUCT, ids, lang);
        List<ProductNode> out = new ArrayList<>(ids.size());
        for (Long id : ids) {
            Product p = byId.get(id);
            if (p == null) continue;
            out.add(toNode(p, cardById.get(id), activeVariants.getOrDefault(id, List.of()), tr.getOrDefault(id, Map.of())));
        }
        return out;
    }

    ProductNode toNode(Product p, ProductCard card, List<ProductVariant> active, Map<String, String> tr) {
        ProductVariant cheapest = active.stream().min(Comparator.comparing(ProductVariant::getPrice)).orElse(null);
        BigDecimal price = cheapest == null ? null : cheapest.getPrice();
        BigDecimal per100 = cheapest == null || cheapest.getGrams() == null ? null
                : cheapest.getPrice().multiply(BigDecimal.valueOf(100)).divide(BigDecimal.valueOf(cheapest.getGrams()), 2, RoundingMode.HALF_UP);
        boolean onSale = price != null && p.getCompareAtPrice() != null && p.getCompareAtPrice().compareTo(price) > 0;
        return ProductNode.builder()
                .pk(p.getId())
                .id(p.getSlug())
                .name(Lang.pick(tr.get("name"), p.getName()))
                .description(Lang.pick(tr.get("description"), p.getDescription()))
                .nutrition(Lang.pick(tr.get("nutrition_info"), p.getNutritionInfo()))
                .served(Lang.pick(tr.get("serving_suggestion"), p.getServingSuggestion()))
                .storage(Lang.pick(tr.get("storage_info"), p.getStorageInfo()))
                .emoji(p.getEmoji() != null ? p.getEmoji() : p.getCategory().getEmoji())
                .tint(p.getTint() != null ? p.getTint() : p.getCategory().getTint())
                .specs(p.getSpecs() == null ? Map.of() : p.getSpecs())
                .categoryId(p.getCategory().getId())
                .subcategoryId(p.getSubcategory().getId())
                .category(p.getCategory().getSlug())
                .subcategory(p.getSubcategory().getSlug())
                .vendorId(p.getVendor().getCode())
                .image(card == null ? null : media.url(card.getCoverImageKey()))
                .price(price)
                .compareAt(p.getCompareAtPrice())
                .unitLabel(cheapest == null ? null : cheapest.getLabel())
                .pricePer100g(per100)
                .inStock(cheapest != null && p.getStatus() == ProductStatus.ACTIVE)
                .isNew(p.isNewArrival())
                .onSale(onSale)
                .hasOptions(card != null && card.isHasOptions())
                .soldByWeight(p.isWeighed())
                .weightStepGrams(p.getWeightStepGrams())
                .maxWeightOptions(p.getMaxWeightOptions() == null ? null : p.getMaxWeightOptions().intValue())
                .status(p.getStatus().dbValue())
                .build();
    }

    private Map<Long, List<ProductVariant>> activeVariantEntities(Collection<Long> ids) {
        Map<Long, List<ProductVariant>> out = new HashMap<>();
        for (ProductVariant v : variants.findByProductIdInOrderByProductIdAscSortOrderAscIdAsc(ids)) {
            if (v.isActive()) out.computeIfAbsent(v.getProductId(), k -> new ArrayList<>()).add(v);
        }
        return out;
    }

    public Map<Long, List<VariantView>> variants(Collection<Long> ids) {
        Map<Long, List<VariantView>> out = new HashMap<>();
        activeVariantEntities(ids).forEach((id, list) -> out.put(id, list.stream().map(mapper::toVariantView).toList()));
        return out;
    }

    public Map<Long, List<OptionGroupView>> optionGroups(Collection<Long> ids, String lang) {
        if (ids.isEmpty()) return Map.of();
        Map<String, String> labels = translations.optionLabels(lang);
        Map<Long, Map<String, List<ProductOptionPrice>>> grouped = new LinkedHashMap<>();
        for (ProductOptionPrice row : optionPrices.findForProducts(ids)) {
            grouped.computeIfAbsent(row.getProductId(), k -> new LinkedHashMap<>())
                    .computeIfAbsent(row.getGroupCode(), k -> new ArrayList<>()).add(row);
        }
        Map<Long, List<OptionGroupView>> out = new HashMap<>();
        grouped.forEach((productId, groups) -> out.put(productId, groups.values().stream().map(rows -> {
            ProductOptionPrice first = rows.getFirst();
            List<OptionGroupView.Choice> choices = rows.stream().map(r -> new OptionGroupView.Choice(
                    r.getChoiceCode(),
                    Lang.pick(labels.get("c:" + r.getGroupCode() + "/" + r.getChoiceCode()), r.getChoiceName()),
                    r.getPrice())).toList();
            return new OptionGroupView(first.getGroupCode(), Lang.pick(labels.get("g:" + first.getGroupCode()), first.getGroupName()),
                    first.getSelectionType(), first.isCut(), choices);
        }).toList()));
        return out;
    }

    /** Photos in position order and the cut → photo map (keyed by the translated cut label). */
    public record ImageSet(List<String> urls, Map<String, String> cutImages) {
        public static final ImageSet EMPTY = new ImageSet(List.of(), Map.of());
    }

    public Map<Long, ImageSet> images(Collection<Long> ids, String lang) {
        if (ids.isEmpty()) return Map.of();
        List<ProductImage> rows = images.findForProducts(ids);
        List<Long> choiceIds = rows.stream().map(ProductImage::getCutOptionChoice).filter(Objects::nonNull).map(c -> c.getId()).distinct().toList();
        Map<Long, String> choiceNames = translations.names(TranslationRepository.Table.OPTION_CHOICE, choiceIds, lang);
        Map<Long, List<String>> urls = new HashMap<>();
        Map<Long, Map<String, String>> cuts = new HashMap<>();
        for (ProductImage i : rows) {
            Long pid = i.getProduct().getId();
            String url = media.url(i.getMediaAsset().getStorageKey());
            urls.computeIfAbsent(pid, k -> new ArrayList<>()).add(url);
            if (i.getCutOptionChoice() != null) {
                String label = Lang.pick(choiceNames.get(i.getCutOptionChoice().getId()), i.getCutOptionChoice().getName());
                cuts.computeIfAbsent(pid, k -> new LinkedHashMap<>()).put(label, url);
            }
        }
        Map<Long, ImageSet> out = new HashMap<>();
        urls.forEach((pid, list) -> out.put(pid, new ImageSet(list, cuts.getOrDefault(pid, Map.of()))));
        return out;
    }

    public Map<Long, List<String>> tags(Collection<Long> ids) {
        if (ids.isEmpty()) return Map.of();
        Map<Long, List<String>> out = new HashMap<>();
        for (Object[] row : products.findTagNames(ids)) {
            out.computeIfAbsent((Long) row[0], k -> new ArrayList<>()).add((String) row[1]);
        }
        return out;
    }

    // ------------------------------------------------------------------ internal snapshots

    public List<ProductSnapshot> snapshotsBySlugs(List<String> slugs, String lang) {
        if (slugs.isEmpty()) return List.of();
        List<String> normalized = slugs.stream().filter(Objects::nonNull).map(ProductReadService::normalize).distinct().toList();
        List<ProductSnapshot> found = snapshots(products.findIdsBySlugs(normalized), lang);
        Map<String, ProductSnapshot> bySlug = found.stream().collect(Collectors.toMap(ProductSnapshot::slug, Function.identity()));
        return normalized.stream().map(bySlug::get).filter(Objects::nonNull).toList();
    }

    public List<ProductSnapshot> snapshots(List<Long> ids, String lang) {
        List<Long> distinct = ids.stream().filter(Objects::nonNull).distinct().toList();
        List<ProductNode> nodes = nodes(distinct, lang);
        if (nodes.isEmpty()) return List.of();
        List<Long> found = nodes.stream().map(ProductNode::pk).toList();
        Map<Long, List<ProductVariant>> vs = activeVariantEntities(found);
        Map<Long, List<OptionGroupView>> groups = optionGroups(found, lang);
        return nodes.stream().map(n -> ProductSnapshot.builder()
                .productId(n.pk()).slug(n.id()).name(n.name()).image(n.image())
                .categorySlug(n.category()).subcategorySlug(n.subcategory())
                .soldByWeight(n.soldByWeight()).active(ProductStatus.ACTIVE.dbValue().equals(n.status()))
                .variants(vs.getOrDefault(n.pk(), List.of()).stream().map(v -> mapper.toSnapshotVariant(v, v.getCompareAtPrice() != null ? v.getCompareAtPrice() : n.compareAt())).toList())
                .optionGroups(groups.getOrDefault(n.pk(), List.of()).stream().map(g -> new ProductSnapshot.OptionGroup(
                        g.id(), g.label(), g.type(),
                        g.choices().stream().map(c -> new ProductSnapshot.Choice(c.id(), c.label(), c.price())).toList())).toList())
                .build()).toList();
    }

    static String normalize(String slug) {
        return slug == null ? null : slug.trim().toLowerCase(Locale.ROOT);
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }
}
