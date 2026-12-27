package com.dailymarket.catalog.service;

import com.dailymarket.catalog.config.MediaProperties;
import com.dailymarket.catalog.domain.Category;
import com.dailymarket.catalog.domain.MediaAsset;
import com.dailymarket.catalog.domain.OptionChoice;
import com.dailymarket.catalog.domain.OptionGroup;
import com.dailymarket.catalog.domain.Product;
import com.dailymarket.catalog.domain.ProductCard;
import com.dailymarket.catalog.domain.ProductImage;
import com.dailymarket.catalog.domain.ProductOptionChoice;
import com.dailymarket.catalog.domain.ProductOptionGroup;
import com.dailymarket.catalog.domain.ProductSource;
import com.dailymarket.catalog.domain.ProductStatus;
import com.dailymarket.catalog.domain.ProductVariant;
import com.dailymarket.catalog.domain.Subcategory;
import com.dailymarket.catalog.domain.Tag;
import com.dailymarket.catalog.domain.Vendor;
import com.dailymarket.catalog.dto.AdminProduct;
import com.dailymarket.catalog.dto.OptionGroupView;
import com.dailymarket.catalog.dto.ProductBulkResult;
import com.dailymarket.catalog.dto.ProductInput;
import com.dailymarket.catalog.repository.CategoryRepository;
import com.dailymarket.catalog.repository.MediaAssetRepository;
import com.dailymarket.catalog.repository.OptionGroupRepository;
import com.dailymarket.catalog.repository.ProductCardRepository;
import com.dailymarket.catalog.repository.ProductOptionChoiceRepository;
import com.dailymarket.catalog.repository.ProductOptionGroupRepository;
import com.dailymarket.catalog.repository.ProductRepository;
import com.dailymarket.catalog.repository.ProductVariantRepository;
import com.dailymarket.catalog.repository.SubcategoryRepository;
import com.dailymarket.catalog.repository.TagRepository;
import com.dailymarket.catalog.repository.TranslationRepository;
import com.dailymarket.catalog.repository.TranslationRepository.Table;
import com.dailymarket.catalog.repository.VendorRepository;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.persistence.audit.AdminAudit;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Admin product management (write side and the admin read model): the products table data, the editor's product,
 * create/update with the weight-vs-fixed size model, delete and bulk actions, and CSV rows. Stock and promotions
 * come from other services and are added by {@link AdminProductQueryService} / {@link ProductEditorService}.
 */
@Service
public class ProductAdminService {

    public static final String DEFAULT_VENDOR = "v-daily";

    private final ProductRepository products;
    private final ProductCardRepository cards;
    private final ProductVariantRepository variants;
    private final CategoryRepository categories;
    private final SubcategoryRepository subcategories;
    private final VendorRepository vendors;
    private final TagRepository tags;
    private final MediaAssetRepository mediaAssets;
    private final OptionGroupRepository optionGroups;
    private final ProductOptionGroupRepository productOptionGroups;
    private final ProductOptionChoiceRepository productOptionChoices;
    private final TranslationRepository translations;
    private final ProductReadService read;
    private final CatalogEventPublisher events;
    private final AdminAudit audit;
    private final MediaProperties media;

    public ProductAdminService(ProductRepository products, ProductCardRepository cards, ProductVariantRepository variants,
                               CategoryRepository categories, SubcategoryRepository subcategories, VendorRepository vendors,
                               TagRepository tags, MediaAssetRepository mediaAssets, OptionGroupRepository optionGroups,
                               ProductOptionGroupRepository productOptionGroups,
                               ProductOptionChoiceRepository productOptionChoices, TranslationRepository translations,
                               ProductReadService read, CatalogEventPublisher events, AdminAudit audit, MediaProperties media) {
        this.products = products;
        this.cards = cards;
        this.variants = variants;
        this.categories = categories;
        this.subcategories = subcategories;
        this.vendors = vendors;
        this.tags = tags;
        this.mediaAssets = mediaAssets;
        this.optionGroups = optionGroups;
        this.productOptionGroups = productOptionGroups;
        this.productOptionChoices = productOptionChoices;
        this.translations = translations;
        this.read = read;
        this.events = events;
        this.audit = audit;
        this.media = media;
    }

    // ------------------------------------------------------------------ admin read model

    /** One product as the products table needs it (before stock and promotions are added). */
    public record RowData(Long pk, String id, String name, String searchText, String category, String subcategory,
                          String image, String emoji, BigDecimal price, BigDecimal priceMax, BigDecimal compareAt,
                          int variants, boolean weighed, String status, boolean isNew, boolean hasOptions,
                          boolean hasPhoto, String source, OffsetDateTime createdAt, List<StockService.Size> sizes) {
        public boolean builtIn() {
            return "demo".equals(source);
        }
    }

    /** Every product with what the table filters and shows, in a constant number of queries. */
    @Transactional(readOnly = true)
    public List<RowData> rows() {
        List<ProductCard> all = cards.findAll();
        if (all.isEmpty()) return List.of();
        List<Long> ids = all.stream().map(ProductCard::getId).toList();
        Map<Long, Product> byId = products.findAllById(ids).stream().collect(Collectors.toMap(Product::getId, Function.identity()));
        Map<Long, List<ProductVariant>> vs = new HashMap<>();
        variants.findByProductIdInOrderByProductIdAscSortOrderAscIdAsc(ids).forEach(v -> vs.computeIfAbsent(v.getProductId(), k -> new ArrayList<>()).add(v));
        Map<Long, Map<String, Map<String, String>>> tr = translations.findAll(Table.PRODUCT, ids);
        Map<Long, List<String>> tagNames = read.tags(ids);
        List<RowData> out = new ArrayList<>(all.size());
        for (ProductCard c : all) {
            Product p = byId.get(c.getId());
            List<ProductVariant> list = vs.getOrDefault(c.getId(), List.of());
            BigDecimal min = list.stream().map(ProductVariant::getPrice).min(Comparator.naturalOrder()).orElse(null);
            BigDecimal max = list.stream().map(ProductVariant::getPrice).max(Comparator.naturalOrder()).orElse(null);
            StringBuilder search = new StringBuilder(c.getSlug()).append(' ').append(c.getName());
            tr.getOrDefault(c.getId(), Map.of()).values().forEach(cols -> search.append(' ').append(Objects.toString(cols.get("name"), "")));
            tagNames.getOrDefault(c.getId(), List.of()).forEach(t -> search.append(' ').append(t));
            List<StockService.Size> sizes = list.stream().filter(ProductVariant::isActive)
                    .map(v -> new StockService.Size(c.getId(), v.getId(), v.getCode(), v.getGrams(), c.isWeighed())).toList();
            out.add(new RowData(c.getId(), c.getSlug(), c.getName(), search.toString().toLowerCase(Locale.ROOT),
                    c.getCategorySlug(), c.getSubcategorySlug(), media.url(c.getCoverImageKey()),
                    p == null ? null : p.getEmoji(), min, max, c.getCompareAtPrice(), list.size(), c.isWeighed(),
                    c.getStatus().dbValue(), c.isNewArrival(), c.isHasOptions(), c.getCoverImageKey() != null,
                    apiSource(c.getSource()), p == null ? null : p.getCreatedAt(), sizes));
        }
        return out;
    }

    /** demo | edited | added (CSV-imported products are "added" for the admin). */
    static String apiSource(ProductSource s) {
        return s == ProductSource.IMPORTED ? "added" : s.dbValue();
    }

    /** The editor's product without stock (0); {@link #sizes} gives what to look up. Unknown slugs are skipped. */
    @Transactional(readOnly = true)
    public List<AdminProduct> details(List<String> slugs) {
        List<Long> ids = slugs == null || slugs.isEmpty()
                ? cards.findAll().stream().map(ProductCard::getId).toList()
                : products.findIdsBySlugs(slugs.stream().map(ProductAdminService::normalize).toList());
        if (ids.isEmpty()) return List.of();
        Map<Long, Product> byId = products.findAllWithRefs(ids).stream().collect(Collectors.toMap(Product::getId, Function.identity()));
        Map<Long, Map<String, Map<String, String>>> tr = translations.findAll(Table.PRODUCT, ids);
        Map<Long, List<String>> tagNames = read.tags(ids);
        Map<Long, ProductReadService.ImageSet> imgs = read.images(ids, "en");
        Map<Long, List<OptionGroupView>> groups = read.optionGroups(ids, "en");
        Map<Long, List<ProductVariant>> vs = new HashMap<>();
        variants.findByProductIdInOrderByProductIdAscSortOrderAscIdAsc(ids).forEach(v -> vs.computeIfAbsent(v.getProductId(), k -> new ArrayList<>()).add(v));
        List<AdminProduct> out = new ArrayList<>();
        Map<String, Long> order = new HashMap<>();
        for (Long id : ids) {
            Product p = byId.get(id);
            if (p == null) continue;
            order.put(p.getSlug(), id);
            out.add(toAdmin(p, vs.getOrDefault(id, List.of()), tr.getOrDefault(id, Map.of()), tagNames.getOrDefault(id, List.of()),
                    imgs.getOrDefault(id, ProductReadService.ImageSet.EMPTY), groups.getOrDefault(id, List.of()), Map.of()));
        }
        if (slugs != null && !slugs.isEmpty()) {
            List<String> wanted = slugs.stream().map(ProductAdminService::normalize).toList();
            out.sort(Comparator.comparingInt(a -> wanted.indexOf(a.id().toLowerCase(Locale.ROOT))));
        }
        return out;
    }

    /** slug (lower case) → database id. */
    @Transactional(readOnly = true)
    public Map<String, Long> pks(Collection<String> slugs) {
        Map<String, Long> out = new HashMap<>();
        if (slugs.isEmpty()) return out;
        products.findAllById(products.findIdsBySlugs(slugs.stream().map(ProductAdminService::normalize).toList()))
                .forEach(p -> out.put(p.getSlug().toLowerCase(Locale.ROOT), p.getId()));
        return out;
    }

    /** The active and inactive sizes of these products by slug, for stock lookups. */
    @Transactional(readOnly = true)
    public List<StockService.Size> sizes(Collection<String> slugs) {
        List<Long> ids = products.findIdsBySlugs(slugs.stream().map(ProductAdminService::normalize).toList());
        if (ids.isEmpty()) return List.of();
        Map<Long, Boolean> weighed = new HashMap<>();
        products.findAllById(ids).forEach(p -> weighed.put(p.getId(), p.isWeighed()));
        return variants.findByProductIdInOrderByProductIdAscSortOrderAscIdAsc(ids).stream()
                .map(v -> new StockService.Size(v.getProductId(), v.getId(), v.getCode(), v.getGrams(), weighed.getOrDefault(v.getProductId(), false)))
                .toList();
    }

    /**
     * Maps a product to the editor's shape. {@code stockByCode}: size code → units (empty map = 0 everywhere).
     */
    AdminProduct toAdmin(Product p, List<ProductVariant> list, Map<String, Map<String, String>> tr, List<String> tagList,
                         ProductReadService.ImageSet imgs, List<OptionGroupView> groups, Map<String, Integer> stockByCode) {
        Map<String, AdminProduct.Translation> i18n = new LinkedHashMap<>();
        for (String lang : TranslationRepository.TRANSLATED_LANGUAGES) {
            Map<String, String> t = tr.getOrDefault(lang, Map.of());
            String name = t.get("name");
            i18n.put(lang, new AdminProduct.Translation(name == null || name.equals(p.getName()) ? "" : name,
                    Objects.toString(t.get("description"), "")));
        }
        List<AdminProduct.Variant> vs = list.stream().map(v -> new AdminProduct.Variant(v.getCode(), v.getLabel(), v.getGrams(),
                v.getPrice(), v.getCompareAtPrice(), stockByCode.getOrDefault(v.getCode(), 0), v.isActive())).toList();
        List<AdminProduct.WeightPoint> points = null;
        if (p.isWeighed() && !list.isEmpty()) {
            List<ProductVariant> priced = list.stream().filter(ProductVariant::isPricePoint).toList();
            if (priced.isEmpty()) priced = List.of(list.getFirst());
            points = priced.stream().filter(v -> v.getGrams() != null)
                    .map(v -> new AdminProduct.WeightPoint(v.getCode(), v.getGrams(), v.getPrice(), stockByCode.getOrDefault(v.getCode(), 0)))
                    .toList();
        }
        Map<String, Object> specs = new LinkedHashMap<>();
        if (p.getSpecs() != null) specs.putAll(p.getSpecs());
        return AdminProduct.builder()
                .id(p.getSlug()).name(p.getName()).i18n(i18n).description(Objects.toString(p.getDescription(), ""))
                .category(p.getCategory().getSlug()).subcategory(p.getSubcategory().getSlug())
                .emoji(p.getEmoji() != null ? p.getEmoji() : p.getCategory().getEmoji())
                .tags(tagList).specs(specs)
                .info(new AdminProduct.Info(p.getNutritionInfo(), p.getServingSuggestion(), p.getStorageInfo()))
                .images(imgs.urls()).cutImages(imgs.cutImages())
                .weighed(p.isWeighed()).maxOptions(p.isWeighed() ? list.size() : null).weightPoints(points)
                .variants(vs).compareAt(p.getCompareAtPrice())
                .optionGroups(groups.stream().map(g -> new AdminProduct.OptionGroup(g.id(), g.label(), g.type(),
                        g.choices().stream().map(c -> new AdminProduct.Choice(c.label(), c.price())).toList())).toList())
                .isNew(p.isNewArrival()).status(p.getStatus().dbValue())
                .builtIn(p.getSource() == ProductSource.DEMO).source(apiSource(p.getSource()))
                .createdAt(p.getCreatedAt()).updatedAt(p.getUpdatedAt())
                .build();
    }

    /** category slug → its subcategory slugs (for {@link ProductRules#validate}). */
    @Transactional(readOnly = true)
    public Map<String, Set<String>> tree() {
        Map<String, Set<String>> out = new LinkedHashMap<>();
        for (Category c : categories.findAllWithSubcategories()) {
            out.put(c.getSlug().toLowerCase(Locale.ROOT), c.getSubcategories().stream()
                    .map(s -> s.getSlug().toLowerCase(Locale.ROOT)).collect(Collectors.toCollection(LinkedHashSet::new)));
        }
        return out;
    }

    @Transactional(readOnly = true)
    public boolean exists(String slug) {
        return products.existsBySlug(normalize(slug));
    }

    // ------------------------------------------------------------------ save

    /** What a save wrote, for the stock sync afterwards. */
    public record Saved(String slug, boolean created, boolean weighed, List<ProductRules.Size> sizes) {}

    /**
     * admin.products.save: id = product slug, or "new" (then the slug comes from body.id or the name).
     * @param source        the source of a new product (added, or imported from CSV)
     * @param requirePhoto  the editor requires a photo; CSV rows don't
     * @param skipUnknownPhotos CSV rows: photo URLs that were never uploaded are left out instead of refused
     */
    @Transactional
    public Saved save(String id, ProductInput in, ProductSource source, boolean requirePhoto, boolean skipUnknownPhotos) {
        boolean create = "new".equalsIgnoreCase(id);
        Product p;
        String slug;
        if (create) {
            slug = ProductRules.slugify(in.id() == null ? "" : in.id(), 48);
            if (slug.isEmpty()) slug = ProductRules.slugify(in.name() == null ? "" : in.name(), 48);
            if (!slug.isEmpty() && products.existsBySlug(slug)) {
                throw ApiException.conflict("ID_TAKEN", "A product with ID “" + slug + "” already exists. Change the name or use Edit.");
            }
            p = null;
        } else {
            slug = normalize(id);
            p = products.findBySlug(slug).orElseThrow(() -> ApiException.notFound("Product", id));
        }
        Map<String, String> fields = ProductRules.validate(in, tree(), requirePhoto);
        if (slug.isEmpty()) fields.putIfAbsent("name", "Name is required (3+ characters).");
        if (!fields.isEmpty()) throw ApiException.validation(fields);

        if (create) {
            p = new Product();
            p.setSlug(slug);
            p.setSource(source == null ? ProductSource.ADDED : source);
            p.setStatus(ProductStatus.ACTIVE);
        } else if (p.getSource() == ProductSource.DEMO) {
            p.setSource(ProductSource.EDITED);
        }
        applyScalars(p, in);
        applyTags(p, in.tags());
        Map<Integer, String> idsByGrams = new HashMap<>();
        p.getVariants().stream().filter(v -> v.getGrams() != null).forEach(v -> idsByGrams.putIfAbsent(v.getGrams(), v.getCode()));
        List<ProductRules.Size> sizes = ProductRules.sizes(in, idsByGrams);
        applyVariants(p, sizes);
        Product saved = products.saveAndFlush(p);
        List<String> images = new ArrayList<>(in.images() == null ? List.of() : in.images());
        if (in.cutImages() != null) in.cutImages().values().stream().filter(Objects::nonNull).filter(u -> !images.contains(u)).forEach(images::add);
        applyImages(saved, images.size() > ProductRules.MAX_PHOTOS ? images.subList(0, ProductRules.MAX_PHOTOS) : images,
                in.cutImages(), skipUnknownPhotos);
        applyOptions(saved, in.optionGroups());
        applyTranslations(saved, in.i18n());
        events.productChanged(saved, false);
        audit.record(create ? "product.create" : "product.update", "product", saved.getSlug(),
                (create ? "Product created: " : "Product updated: ") + saved.getName() + " (" + saved.getSlug() + ")",
                Map.of("status", saved.getStatus().dbValue(), "variants", saved.getVariants().size()));
        return new Saved(saved.getSlug(), create, saved.isWeighed(), sizes);
    }

    private void applyScalars(Product p, ProductInput in) {
        Category category = categories.findBySlug(normalize(in.category()))
                .orElseThrow(() -> ApiException.validation("category", "Choose a category."));
        Subcategory sub = subcategories.findByCategoryIdAndSlug(category.getId(), normalize(in.subcategory()))
                .orElseThrow(() -> ApiException.validation("subcategory", "Choose a subcategory."));
        p.setCategory(category);
        p.setSubcategory(sub);
        if (p.getVendor() == null) {
            Vendor v = vendors.findByCode(DEFAULT_VENDOR)
                    .orElseThrow(() -> ApiException.businessRule("NO_VENDOR", "The default vendor " + DEFAULT_VENDOR + " is missing."));
            p.setVendor(v);
        }
        String name = in.name().trim();
        p.setName(name);
        p.setDescription(blank(in.description()) ? name + ", freshly packed by DailyMarket." : in.description().trim());
        ProductInput.Info info = in.info();
        p.setNutritionInfo(info == null ? null : trimToNull(info.nutrition()));
        p.setServingSuggestion(info == null ? null : trimToNull(info.served()));
        p.setStorageInfo(info == null ? null : trimToNull(info.storage()));
        Map<String, Object> specs = new LinkedHashMap<>();
        if (in.specs() != null) in.specs().forEach((k, v) -> { if (!blank(k) && !blank(v)) specs.put(k.trim(), v.trim()); });
        p.setSpecs(specs);
        String emoji = !blank(in.emoji()) ? in.emoji().trim() : p.getEmoji() != null ? p.getEmoji()
                : category.getEmoji() != null ? category.getEmoji() : "🛒";
        p.setEmoji(emoji);
        if (p.getTint() == null) p.setTint(category.getTint());
        boolean weighed = Boolean.TRUE.equals(in.weighed());
        p.setWeighed(weighed);
        p.setWeightStepGrams(weighed ? WeightRules.STEP : null);
        p.setMaxWeightOptions(weighed ? (short) Math.min(WeightRules.MAX_OPTIONS, in.maxOptions() == null ? WeightRules.MAX_OPTIONS : in.maxOptions()) : null);
        p.setCompareAtPrice(in.compareAt() == null || in.compareAt().signum() <= 0 ? null : ProductRules.money(in.compareAt()));
        p.setNewArrival(Boolean.TRUE.equals(in.isNew()));
        if (in.status() != null) p.setStatus(ProductStatus.parse(in.status()));
    }

    private void applyTags(Product p, List<String> names) {
        if (names == null) return;
        Set<Tag> wanted = new LinkedHashSet<>();
        for (String raw : names) {
            if (blank(raw)) continue;
            String name = raw.trim();
            Tag tag = tags.findByNameInsensitive(name).orElseGet(() -> {
                Tag t = new Tag();
                t.setName(name);
                return tags.save(t);
            });
            wanted.add(tag);
        }
        p.getTags().clear();
        p.getTags().addAll(wanted);
    }

    /** Upserts sizes by code (keeps database ids stable for carts and orders); sizes left out are removed. */
    private void applyVariants(Product p, List<ProductRules.Size> sizes) {
        Map<String, ProductVariant> existing = new LinkedHashMap<>();
        p.getVariants().forEach(v -> existing.put(v.getCode().toLowerCase(Locale.ROOT), v));
        List<ProductVariant> result = new ArrayList<>();
        int sort = 1;
        for (ProductRules.Size s : sizes) {
            ProductVariant v = existing.get(s.code().toLowerCase(Locale.ROOT));
            if (v == null) {
                v = new ProductVariant();
                v.setProduct(p);
                v.setCode(s.code());
                v.setSku((p.getSlug() + "-" + s.code()).toUpperCase(Locale.ROOT));
            }
            v.setLabel(s.label());
            v.setGrams(s.grams());
            v.setPrice(s.price());
            v.setCompareAtPrice(s.compareAt());
            v.setPricePoint(s.pricePoint());
            v.setActive(s.active());
            v.setSortOrder(sort++);
            result.add(v);
        }
        p.getVariants().clear();
        p.getVariants().addAll(result);
    }

    /** Replaces the photo list (position = list order) and the cut → photo links. */
    private void applyImages(Product p, List<String> refs, Map<String, String> cutImages, boolean skipUnknown) {
        List<MediaAsset> assets = new ArrayList<>();
        Map<String, MediaAsset> byRef = new HashMap<>();
        for (String ref : refs) {
            if (blank(ref)) continue;
            MediaAsset a = skipUnknown ? findMedia(ref) : resolveMedia(ref);
            if (a == null) continue;
            byRef.put(ref, a);
            if (assets.stream().noneMatch(x -> x.getId().equals(a.getId()))) assets.add(a);
        }
        if (skipUnknown && assets.isEmpty()) return;   // CSV row without usable photos: keep the current ones
        Map<Long, OptionChoice> cuts = resolveCuts(cutImages == null ? Map.of() : cutImages, byRef);
        p.getImages().clear();
        products.flush();   // delete old rows before inserting: (product_id, position) is unique
        short position = 0;
        for (MediaAsset a : assets) {
            ProductImage img = new ProductImage();
            img.setProduct(p);
            img.setMediaAsset(a);
            img.setPosition(position++);
            img.setCutOptionChoice(cuts.get(a.getId()));
            p.getImages().add(img);
        }
        products.flush();
    }

    private Map<Long, OptionChoice> resolveCuts(Map<String, String> cutImages, Map<String, MediaAsset> byRef) {
        if (cutImages.isEmpty()) return Map.of();
        OptionGroup cutGroup = optionGroups.findAllWithChoices().stream().filter(OptionGroup::isCut).findFirst().orElse(null);
        Map<Long, OptionChoice> out = new HashMap<>();
        cutImages.forEach((choiceRef, imageRef) -> {
            if (blank(imageRef)) return;
            OptionChoice choice = cutGroup == null ? null : cutGroup.getChoices().stream()
                    .filter(c -> c.getCode().equalsIgnoreCase(choiceRef) || c.getName().equalsIgnoreCase(choiceRef))
                    .findFirst().orElse(null);
            if (choice == null) throw ApiException.validation("cutImages", "Unknown cutting type “" + choiceRef + "”.");
            MediaAsset asset = byRef.get(imageRef);
            if (asset == null) return;
            if (out.containsValue(choice)) throw ApiException.validation("cutImages", "“" + choiceRef + "” has more than one photo.");
            out.put(asset.getId(), choice);
        });
        return out;
    }

    /** "med_<uuid>", a CDN URL or a storage key → the uploaded media asset, or 400. */
    MediaAsset resolveMedia(String ref) {
        MediaAsset a = findMedia(ref);
        if (a == null) throw ApiException.validation("images", "Photo " + ref + " was not found. Upload it first.");
        return a;
    }

    MediaAsset findMedia(String ref) {
        String r = ref.trim();
        if (r.startsWith(MediaAsset.API_PREFIX)) {
            try {
                return mediaAssets.findByPublicId(UUID.fromString(r.substring(MediaAsset.API_PREFIX.length()))).orElse(null);
            } catch (IllegalArgumentException e) {
                return null;
            }
        }
        return mediaAssets.findByStorageKey(media.key(r)).orElse(null);
    }

    /** Replaces the product's option groups and per-product choice prices (groups by id, choices by label). */
    private void applyOptions(Product p, List<ProductInput.OptionGroupInput> inputs) {
        if (inputs == null) return;
        productOptionChoices.deleteByProduct(p.getId());
        productOptionGroups.deleteByProduct(p.getId());
        Map<String, OptionGroup> library = optionGroups.findAllWithChoices().stream()
                .collect(Collectors.toMap(g -> g.getCode().toLowerCase(Locale.ROOT), g -> g));
        int sort = 1;
        Set<String> seenGroups = new LinkedHashSet<>();
        for (ProductInput.OptionGroupInput gi : inputs) {
            OptionGroup g = gi.id() == null ? null : library.get(gi.id().trim().toLowerCase(Locale.ROOT));
            if (g == null) throw ApiException.validation("optionGroups", "Unknown option group “" + gi.id() + "”.");
            List<ProductInput.ChoiceInput> choices = gi.choices() == null ? List.of() : gi.choices();
            if (choices.isEmpty() || !seenGroups.add(g.getCode())) continue;
            productOptionGroups.save(new ProductOptionGroup(p.getId(), g.getId(), sort++));
            Set<Long> seenChoices = new LinkedHashSet<>();
            for (ProductInput.ChoiceInput ci : choices) {
                OptionChoice c = g.getChoices().stream()
                        .filter(x -> (ci.label() != null && x.getName().equalsIgnoreCase(ci.label().trim()))
                                || (ci.id() != null && x.getCode().equalsIgnoreCase(ci.id())))
                        .findFirst()
                        .orElseThrow(() -> ApiException.validation("optionGroups", "Unknown option “" + ci.label() + "” in " + g.getName() + "."));
                if (!seenChoices.add(c.getId())) continue;
                productOptionChoices.save(new ProductOptionChoice(p.getId(), g.getId(), c.getId(), ProductRules.money(ci.price())));
            }
        }
        productOptionChoices.flush();
    }

    /** zh / ms name and description; other translated columns are kept. A blank name falls back to English. */
    private void applyTranslations(Product p, Map<String, ProductInput.Translation> i18n) {
        if (i18n == null) return;
        Map<String, Map<String, String>> current = translations.findAll(Table.PRODUCT, List.of(p.getId())).getOrDefault(p.getId(), Map.of());
        for (String lang : TranslationRepository.TRANSLATED_LANGUAGES) {
            ProductInput.Translation t = i18n.get(lang);
            Map<String, String> values = new HashMap<>(current.getOrDefault(lang, Map.of()));
            String name = t == null ? null : trimToNull(t.name());
            String description = t == null ? null : trimToNull(t.description());
            values.put("name", name != null ? name : description != null ? p.getName() : null);
            values.put("description", description);
            boolean keepOthers = values.get("nutrition_info") != null || values.get("serving_suggestion") != null || values.get("storage_info") != null;
            if (values.get("name") == null && keepOthers) values.put("name", p.getName());
            translations.upsert(Table.PRODUCT, p.getId(), lang, values);
        }
    }

    // ------------------------------------------------------------------ delete and bulk

    /** admin.products.delete: demo products can be edited but not deleted (409 BUILT_IN). */
    @Transactional
    public void delete(String id) {
        Product p = products.findBySlug(normalize(id)).orElseThrow(() -> ApiException.notFound("Product", id));
        if (p.getSource() == ProductSource.DEMO) {
            throw ApiException.conflict("BUILT_IN", "Demo catalogue products can be edited but not deleted.");
        }
        events.productChanged(p, true);
        audit.record("product.delete", "product", p.getSlug(), "Product deleted: " + p.getName() + " (" + p.getSlug() + ")");
        products.delete(p);
        products.flush();
    }

    /**
     * admin.products.bulk: status change or delete for the table selection. Each id succeeds or is reported in
     * {@code failed} (NOT_FOUND, BUILT_IN); one transaction.
     */
    @Transactional
    public ProductBulkResult bulk(String action, String status, List<String> ids) {
        if (ids == null || ids.isEmpty()) throw ApiException.validation("ids", "Select at least one product.");
        if (ids.size() > 500) throw ApiException.validation("ids", "Up to 500 products at a time.");
        ProductStatus target = null;
        if ("status".equals(action)) {
            if (status == null || !List.of("active", "draft", "archived").contains(status)) throw ApiException.validation("status", "Unknown status.");
            target = ProductStatus.parse(status);
        } else if (!"delete".equals(action)) {
            throw ApiException.validation("action", "Unknown bulk action.");
        }
        List<String> ok = new ArrayList<>();
        List<ProductBulkResult.Failure> failed = new ArrayList<>();
        for (String slug : ids) {
            Product p = slug == null ? null : products.findBySlug(normalize(slug)).orElse(null);
            if (p == null) {
                failed.add(new ProductBulkResult.Failure(slug, "NOT_FOUND", slug + " was not found."));
                continue;
            }
            if (target != null) {
                if (p.getStatus() != target) {
                    p.setStatus(target);
                    if (p.getSource() == ProductSource.DEMO) p.setSource(ProductSource.EDITED);
                    events.productChanged(p, false);
                }
            } else if (p.getSource() == ProductSource.DEMO) {
                failed.add(new ProductBulkResult.Failure(slug, "BUILT_IN", p.getName() + ": demo catalogue products can be edited but not deleted."));
                continue;
            } else {
                events.productChanged(p, true);
                products.delete(p);
            }
            ok.add(p.getSlug());
        }
        products.flush();
        audit.record("delete".equals(action) ? "product.bulk_delete" : "product.bulk_status", "product", "bulk",
                "delete".equals(action) ? "Products deleted (bulk): " + String.join(", ", ok) : "Products set to " + status + " (bulk): " + String.join(", ", ok),
                Map.of("ids", ok, "failed", failed.size()));
        return new ProductBulkResult(ok, failed);
    }

    static String normalize(String slug) {
        return slug == null ? "" : slug.trim().toLowerCase(Locale.ROOT);
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    private static String trimToNull(String s) {
        return blank(s) ? null : s.trim();
    }
}
