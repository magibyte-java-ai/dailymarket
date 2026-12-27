package com.dailymarket.catalog.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.Map;

/**
 * Category with its subcategories (frontend Category; the header "Shop" menu and category tiles). Subcategory
 * {@code productCount}: products for sale (storefront) or all products (admin). Admin-only members (taxClass,
 * active, sortOrder, i18n, productCount) are omitted on the storefront.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record CategoryView(String id, String label, String emoji, String image, String tint, List<SubcategoryView> subcategories,
                           String taxClass, Boolean active, Integer sortOrder, Map<String, String> i18n, Long productCount) {

    public CategoryView(String id, String label, String emoji, String image, List<SubcategoryView> subcategories,
                        String taxClass, Boolean active, Integer sortOrder, Map<String, String> i18n) {
        this(id, label, emoji, image, null, subcategories, taxClass, active, sortOrder, i18n, null);
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record SubcategoryView(String id, String label, long productCount, Map<String, String> i18n) {}
}