package com.dailymarket.catalog.controller;

import com.dailymarket.catalog.config.Lang;
import com.dailymarket.catalog.dto.CategoryView;
import com.dailymarket.catalog.dto.PageResult;
import com.dailymarket.catalog.dto.ProductDetail;
import com.dailymarket.catalog.dto.ProductFilter;
import com.dailymarket.catalog.dto.ProductSummary;
import com.dailymarket.catalog.dto.Suggestions;
import com.dailymarket.catalog.service.CategoryService;
import com.dailymarket.catalog.service.StorefrontService;
import com.dailymarket.platform.security.CurrentUser;
import com.dailymarket.platform.web.ApiResponse;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Storefront catalogue (public, cacheable): catalog.categories, products, product, search, suggestions. */
@RestController
@Validated
public class CatalogController {

    private final StorefrontService storefront;
    private final CategoryService categories;

    public CatalogController(StorefrontService storefront, CategoryService categories) {
        this.storefront = storefront;
        this.categories = categories;
    }

    /** catalog.categories */
    @GetMapping("/categories")
    public ResponseEntity<ApiResponse<List<CategoryView>>> categories(
            @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false) String acceptLanguage) {
        return PublicCache.ok(ApiResponse.of(categories.publicCategories(Lang.resolve(acceptLanguage))));
        // the header "Shop" menu reads this too: categories, subcategories and their product counts
    }

    /** catalog.products */
    @GetMapping("/products")
    public ResponseEntity<ApiResponse<List<ProductSummary>>> products(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String subcategory,
            @RequestParam(required = false) String tag,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) Boolean inStock,
            @RequestParam(required = false) Boolean deals,
            @RequestParam(required = false) List<String> ids,
            @RequestParam(required = false) String exclude,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int pageSize,
            @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false) String acceptLanguage) {
        // ids=a,b,c (or repeated); category=deals is the "Weekly Deals" tab; unknown sorts fall back to best
        List<String> slugs = ids == null ? null : ids.stream().flatMap(s -> java.util.Arrays.stream(s.split(",")))
                .map(String::trim).filter(s -> !s.isEmpty()).toList();
        PageResult<ProductSummary> r = storefront.products(
                new ProductFilter(category, subcategory, tag, sort, inStock, deals, slugs, exclude), page, pageSize, Lang.resolve(acceptLanguage));
        return PublicCache.ok(ApiResponse.list(r.items(), r.page(), r.pageSize(), r.total()));
    }

    /** catalog.product (id = product slug) */
    @GetMapping("/products/{id}")
    public ResponseEntity<ApiResponse<ProductDetail>> product(
            @PathVariable String id,
            @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false) String acceptLanguage,
            CurrentUser user) {
        String lang = Lang.resolve(acceptLanguage);
        if (user.isCustomer()) {
            // personal (stockAlert): never stored by shared caches
            return ResponseEntity.ok().cacheControl(org.springframework.http.CacheControl.noStore())
                    .header(HttpHeaders.VARY, HttpHeaders.ACCEPT_LANGUAGE + ", " + HttpHeaders.AUTHORIZATION)
                    .body(ApiResponse.of(storefront.product(id, lang, user.requireCustomerId())));
        }
        ProductDetail body = storefront.product(id, lang);   // first: a fallback while building it turns caching off
        return ResponseEntity.ok().cacheControl(PublicCache.policy())
                .header(HttpHeaders.VARY, HttpHeaders.ACCEPT_LANGUAGE + ", " + HttpHeaders.AUTHORIZATION)
                .body(ApiResponse.of(body));
    }

    /** catalog.search */
    @GetMapping("/search")
    public ResponseEntity<ApiResponse<List<ProductSummary>>> search(
            @RequestParam(defaultValue = "") @Size(max = 100) String q,
            @RequestParam(required = false) String sort,
            @RequestParam(defaultValue = "1") @Min(1) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int pageSize,
            @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false) String acceptLanguage) {
        // an empty query finds nothing (frontend mock), not an error
        if (q.isBlank()) return PublicCache.ok(ApiResponse.list(List.of(), page, pageSize, 0));
        PageResult<ProductSummary> r = storefront.search(q, sort, page, pageSize, Lang.resolve(acceptLanguage));
        return PublicCache.ok(ApiResponse.list(r.items(), r.page(), r.pageSize(), r.total()));
    }

    /** catalog.suggestions */
    @GetMapping("/search/suggestions")
    public ResponseEntity<ApiResponse<Suggestions>> suggestions(
            @RequestParam(defaultValue = "") @Size(max = 100) String q,
            @RequestHeader(value = HttpHeaders.ACCEPT_LANGUAGE, required = false) String acceptLanguage) {
        return PublicCache.ok(ApiResponse.of(storefront.suggestions(q, Lang.resolve(acceptLanguage))));
    }
}