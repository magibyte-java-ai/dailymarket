package com.dailymarket.catalog.service;

import com.dailymarket.catalog.config.Lang;
import com.dailymarket.catalog.config.MediaProperties;
import com.dailymarket.catalog.domain.Category;
import com.dailymarket.catalog.domain.ProductStatus;
import com.dailymarket.catalog.domain.Subcategory;
import com.dailymarket.catalog.dto.CategoryInput;
import com.dailymarket.catalog.dto.CategoryView;
import com.dailymarket.catalog.dto.CategoryView.SubcategoryView;
import com.dailymarket.catalog.dto.SubcategoryInput;
import com.dailymarket.catalog.repository.CategoryRepository;
import com.dailymarket.catalog.repository.ProductRepository;
import com.dailymarket.catalog.repository.SubcategoryRepository;
import com.dailymarket.catalog.repository.TranslationRepository;
import com.dailymarket.catalog.repository.TranslationRepository.Table;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.persistence.audit.AdminAudit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Categories and subcategories: storefront reads and admin changes. */
@Service
public class CategoryService {

    private final CategoryRepository categories;
    private final SubcategoryRepository subcategories;
    private final ProductRepository products;
    private final TranslationRepository translations;
    private final CatalogEventPublisher events;
    private final AdminAudit audit;
    private final MediaProperties media;

    public CategoryService(CategoryRepository categories, SubcategoryRepository subcategories, ProductRepository products,
                           TranslationRepository translations, CatalogEventPublisher events, AdminAudit audit,
                           MediaProperties media) {
        this.categories = categories;
        this.subcategories = subcategories;
        this.products = products;
        this.translations = translations;
        this.events = events;
        this.audit = audit;
        this.media = media;
    }

    // ------------------------------------------------------------------ reads

    /** Active categories with their active subcategories and active product counts, in the caller's language. */
    @Transactional(readOnly = true)
    public List<CategoryView> publicCategories(String lang) {
        List<Category> all = categories.findAllWithSubcategories().stream().filter(Category::isActive).toList();
        return views(all, lang, false);
    }

    @Transactional(readOnly = true)
    public CategoryView publicCategory(String slug, String lang) {
        Category c = categories.findBySlug(normalize(slug)).filter(Category::isActive)
                .orElseThrow(() -> ApiException.notFound("Category", slug));
        return views(List.of(c), lang, false).getFirst();
    }

    /** GraphQL batch load (Product.category). */
    @Transactional(readOnly = true)
    public Map<Long, CategoryView> byIds(Collection<Long> ids, String lang) {
        List<Category> found = categories.findAllById(ids);
        List<CategoryView> views = views(found, lang, false);
        Map<Long, CategoryView> out = new HashMap<>();
        for (int i = 0; i < found.size(); i++) out.put(found.get(i).getId(), views.get(i));
        return out;
    }

    /** GraphQL batch load (Product.subcategory). */
    @Transactional(readOnly = true)
    public Map<Long, SubcategoryView> subcategoriesByIds(Collection<Long> ids, String lang) {
        Map<Long, String> names = translations.names(Table.SUBCATEGORY, ids, lang);
        Map<Long, Long> counts = productCounts();
        Map<Long, SubcategoryView> out = new HashMap<>();
        for (Subcategory s : subcategories.findAllById(ids)) {
            out.put(s.getId(), new SubcategoryView(s.getSlug(), Lang.pick(names.get(s.getId()), s.getName()),
                    counts.getOrDefault(s.getId(), 0L), null));
        }
        return out;
    }

    private List<CategoryView> views(List<Category> list, String lang, boolean admin) {
        List<Long> catIds = list.stream().map(Category::getId).toList();
        List<Long> subIds = list.stream().flatMap(c -> c.getSubcategories().stream())
                .filter(s -> admin || s.isActive()).map(Subcategory::getId).toList();
        Map<Long, String> catNames = translations.names(Table.CATEGORY, catIds, lang);
        Map<Long, String> subNames = translations.names(Table.SUBCATEGORY, subIds, lang);
        Map<Long, Map<String, Map<String, String>>> catI18n = admin ? translations.findAll(Table.CATEGORY, catIds) : Map.of();
        Map<Long, Map<String, Map<String, String>>> subI18n = admin ? translations.findAll(Table.SUBCATEGORY, subIds) : Map.of();
        Map<Long, Long> counts = admin ? allProductCounts() : productCounts();
        List<CategoryView> out = new ArrayList<>();
        for (Category c : list) {
            List<SubcategoryView> subs = c.getSubcategories().stream()
                    .filter(s -> admin || s.isActive())
                    .map(s -> new SubcategoryView(s.getSlug(), Lang.pick(subNames.get(s.getId()), s.getName()),
                            counts.getOrDefault(s.getId(), 0L), admin ? flatten(subI18n.get(s.getId())) : null))
                    .toList();
            long total = c.getSubcategories().stream().mapToLong(s -> counts.getOrDefault(s.getId(), 0L)).sum();
            out.add(new CategoryView(c.getSlug(), Lang.pick(catNames.get(c.getId()), c.getName()), c.getEmoji(),
                    media.url(c.getImageUrl()), c.getTint(), subs,
                    admin ? c.getTaxClass() : null, admin ? c.isActive() : null, admin ? c.getSortOrder() : null,
                    admin ? flatten(catI18n.get(c.getId())) : null, admin ? total : null));
        }
        return out;
    }

    private Map<Long, Long> productCounts() {
        Map<Long, Long> counts = new HashMap<>();
        for (Object[] row : products.countBySubcategory(ProductStatus.ACTIVE)) counts.put((Long) row[0], (Long) row[1]);
        return counts;
    }

    /** Every product, whatever its status (Admin › Categories counts). */
    private Map<Long, Long> allProductCounts() {
        Map<Long, Long> counts = new HashMap<>();
        for (Object[] row : products.countAllBySubcategory()) counts.put((Long) row[0], (Long) row[1]);
        return counts;
    }

    private static Map<String, String> flatten(Map<String, Map<String, String>> byLang) {
        Map<String, String> out = new LinkedHashMap<>();
        if (byLang != null) byLang.forEach((lang, cols) -> out.put(lang, cols.get("name")));
        return out;
    }

    // ------------------------------------------------------------------ admin

    /** admin.categories.save: id = category slug, or "new". */
    @Transactional
    public CategoryView save(String id, CategoryInput in) {
        boolean create = "new".equalsIgnoreCase(id);
        Category c;
        if (create) {
            String slug;
            if (in.slug() != null) {
                slug = in.slug();
                if (categories.findBySlug(slug).isPresent()) {
                    throw ApiException.conflict("ID_TAKEN", "A category with ID “" + slug + "” already exists.");
                }
            } else {
                slug = ProductRules.uniqueId(in.label(), s -> categories.findBySlug(s).isPresent(), "category");
            }
            c = new Category();
            c.setSlug(slug);
            c.setSortOrder(in.sortOrder() != null ? in.sortOrder() : (int) categories.count() + 1);
        } else {
            c = categories.findBySlug(normalize(id)).orElseThrow(() -> ApiException.notFound("Category", id));
        }
        String label = in.label().trim();
        categories.findByNameInsensitive(label)
                .filter(other -> !Objects.equals(other.getId(), c.getId()))
                .ifPresent(other -> { throw ApiException.conflict("NAME_TAKEN", "\"" + label + "\" already exists."); });
        // prototype: a new category needs at least one subcategory, because products need one
        boolean hasSub = in.subcategories() != null && in.subcategories().stream().anyMatch(s -> s != null && !s.isBlank());
        if (create && !hasSub) throw ApiException.validation("subcategories", "Add at least one subcategory. Products need one.");
        c.setName(label);
        if (in.emoji() != null || create) c.setEmoji(in.emoji() == null || in.emoji().isBlank() ? "📦" : in.emoji().trim());
        if (in.image() != null) c.setImageUrl(in.image().isBlank() ? null : media.key(in.image()));
        if (in.taxClass() != null) c.setTaxClass(in.taxClass());
        if (in.sortOrder() != null) c.setSortOrder(in.sortOrder());
        if (in.active() != null) c.setActive(in.active());
        if (in.subcategories() != null) {
            for (String raw : in.subcategories()) {
                if (raw == null || raw.isBlank()) continue;
                String subLabel = raw.trim();
                boolean exists = c.getSubcategories().stream().anyMatch(s -> s.getName().equalsIgnoreCase(subLabel));
                if (!exists) {
                    String subSlug = ProductRules.uniqueId(subLabel, x -> c.getSubcategories().stream().anyMatch(s -> s.getSlug().equalsIgnoreCase(x)), "sub");
                    Subcategory s = new Subcategory();
                    s.setCategory(c);
                    s.setSlug(subSlug);
                    s.setName(subLabel.trim());
                    s.setSortOrder(c.getSubcategories().size() + 1);
                    c.getSubcategories().add(s);
                }
            }
        }
        Category saved = categories.saveAndFlush(c);
        if (in.i18n() != null) {
            in.i18n().forEach((lang, name) -> translations.upsert(Table.CATEGORY, saved.getId(), lang, Map.of("name", name == null ? "" : name)));
        }
        events.categoryChanged(saved, false);
        audit.record(create ? "category.create" : "category.update", "category", saved.getSlug(),
                (create ? "Added category " : "Updated category ") + saved.getName(),
                Map.of("label", saved.getName(), "active", saved.isActive()));
        return views(List.of(saved), Lang.DEFAULT, true).getFirst();
    }

    /** admin.categories.delete: only empty categories (409 NOT_EMPTY). */
    @Transactional
    public void delete(String id) {
        Category c = categories.findBySlug(normalize(id)).orElseThrow(() -> ApiException.notFound("Category", id));
        long count = products.countByCategoryId(c.getId());
        if (count > 0) {
            throw ApiException.conflict("NOT_EMPTY", c.getName() + " still has " + count + " product(s). Move or delete them first.");
        }
        if (categories.count() <= 1) throw ApiException.businessRule("LAST_CATEGORY", "Keep at least one category.");
        events.categoryChanged(c, true);
        audit.record("category.delete", "category", c.getSlug(), "Deleted category " + c.getName());
        categories.delete(c);
    }

    /** admin.subcategories.save (POST /admin/categories/:id/subcategories). */
    @Transactional
    public SubcategoryView addSubcategory(String categoryId, SubcategoryInput in) {
        Category c = categories.findBySlug(normalize(categoryId)).orElseThrow(() -> ApiException.notFound("Category", categoryId));
        String label = in.label().trim();
        if (c.getSubcategories().stream().anyMatch(x -> x.getName().equalsIgnoreCase(label))) {
            throw ApiException.conflict("NAME_TAKEN", label + " already exists in " + c.getName() + ".");
        }
        String slug = in.slug() != null ? in.slug()
                : ProductRules.uniqueId(label, x -> c.getSubcategories().stream().anyMatch(y -> y.getSlug().equalsIgnoreCase(x)), "sub");
        if (subcategories.findByCategoryIdAndSlug(c.getId(), slug).isPresent()) {
            throw ApiException.conflict("NAME_TAKEN", label + " already exists in " + c.getName() + ".");
        }
        Subcategory s = new Subcategory();
        s.setCategory(c);
        s.setSlug(slug);
        s.setName(label);
        s.setSortOrder(c.getSubcategories().size() + 1);
        c.getSubcategories().add(s);
        Subcategory saved = subcategories.saveAndFlush(s);
        if (in.i18n() != null) {
            in.i18n().forEach((lang, name) -> translations.upsert(Table.SUBCATEGORY, saved.getId(), lang, Map.of("name", name == null ? "" : name)));
        }
        events.categoryChanged(c, false);
        audit.record("subcategory.create", "category", c.getSlug(), "Added subcategory " + label + " to " + c.getName(),
                Map.of("subcategory", slug));
        return new SubcategoryView(saved.getSlug(), saved.getName(), 0, in.i18n());
    }

    /** admin.subcategories.delete: only empty subcategories (409 NOT_EMPTY). */
    @Transactional
    public void deleteSubcategory(String categoryId, String subId) {
        Category c = categories.findBySlug(normalize(categoryId)).orElseThrow(() -> ApiException.notFound("Category", categoryId));
        Subcategory s = subcategories.findByCategoryIdAndSlug(c.getId(), normalize(subId))
                .orElseThrow(() -> ApiException.notFound("Subcategory", subId));
        long count = products.countBySubcategoryId(s.getId());
        if (count > 0) {
            throw ApiException.conflict("NOT_EMPTY", s.getName() + " still has " + count + " product(s). Move them first.");
        }
        if (c.getSubcategories().size() <= 1) {
            throw ApiException.businessRule("LAST_SUBCATEGORY", c.getName() + " needs at least one subcategory.");
        }
        c.getSubcategories().remove(s);
        subcategories.delete(s);
        events.categoryChanged(c, false);
        audit.record("subcategory.delete", "category", c.getSlug(), "Removed subcategory " + s.getName() + " from " + c.getName(),
                Map.of("subcategory", s.getSlug()));
    }

    private static String normalize(String slug) {
        return slug == null ? null : slug.trim().toLowerCase(Locale.ROOT);
    }
}
