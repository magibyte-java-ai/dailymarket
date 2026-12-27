package com.dailymarket.catalog.graphql;

import com.dailymarket.catalog.client.ReviewClient;
import com.dailymarket.catalog.config.GraphQlConfig;
import com.dailymarket.catalog.config.Lang;
import com.dailymarket.catalog.dto.CategoryView;
import com.dailymarket.catalog.dto.CategoryView.SubcategoryView;
import com.dailymarket.catalog.dto.OptionGroupView;
import com.dailymarket.catalog.dto.PageResult;
import com.dailymarket.catalog.dto.ProductFilter;
import com.dailymarket.catalog.dto.ProductNode;
import com.dailymarket.catalog.dto.ReviewSummary;
import com.dailymarket.catalog.dto.ReviewView;
import com.dailymarket.catalog.dto.VariantView;
import com.dailymarket.catalog.service.CategoryService;
import com.dailymarket.catalog.service.ProductReadService;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.error.ErrorCode;
import graphql.GraphQLContext;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.graphql.data.method.annotation.Argument;
import org.springframework.graphql.data.method.annotation.BatchMapping;
import org.springframework.graphql.data.method.annotation.QueryMapping;
import org.springframework.graphql.data.method.annotation.SchemaMapping;
import org.springframework.stereotype.Controller;

/**
 * GraphQL storefront API ({@code /graphql}). Top-level queries load {@link ProductNode}s in batch; every nested
 * list (variants, options, photos, tags, category, rating) is a {@code @BatchMapping}, so a page of 20 products with
 * all nested fields costs a fixed number of queries. Ratings come from dm-review-app-service through {@link ReviewClient}
 * (circuit breaker + fallback): when it is down, reviewSummary is empty and reviews is [] instead of an error.
 */
@Controller
public class ProductGraphQlController {

    public record ProductPage(List<ProductNode> items, int page, int pageSize, long total) {
        static ProductPage of(PageResult<ProductNode> r) {
            return new ProductPage(r.items(), r.page(), r.pageSize(), r.total());
        }
    }

    public record Spec(String name, String value) {}

    public record CutImage(String cut, String url) {}

    public record RatingBucket(int stars, int count) {}

    public record GqlReviewSummary(int count, BigDecimal average, List<RatingBucket> distribution, int withMedia) {
        static GqlReviewSummary of(ReviewSummary s) {
            List<RatingBucket> buckets = new ArrayList<>();
            for (int stars = 5; stars >= 1; stars--) {
                Integer n = s.distribution() == null ? null : s.distribution().get(String.valueOf(stars));
                buckets.add(new RatingBucket(stars, n == null ? 0 : n));
            }
            return new GqlReviewSummary(s.reviewCount(), s.averageRating(), buckets, s.withMedia());
        }
    }

    static final int MAX_REVIEWS = 20;

    /** GraphQL ProductSort enum. */
    public enum ProductSort { BEST, DISCOUNT, LATEST, PRICE_ASC, PRICE_DESC }

    private final ProductReadService read;
    private final CategoryService categories;
    private final ReviewClient reviews;
    private final com.dailymarket.catalog.service.StorefrontService storefront;
    private final com.dailymarket.catalog.service.StockService stock;

    public ProductGraphQlController(ProductReadService read, CategoryService categories, ReviewClient reviews,
                                    com.dailymarket.catalog.service.StorefrontService storefront,
                                    com.dailymarket.catalog.service.StockService stock) {
        this.read = read;
        this.categories = categories;
        this.reviews = reviews;
        this.storefront = storefront;
        this.stock = stock;
    }

    // ------------------------------------------------------------------ queries

    @QueryMapping
    public ProductNode product(@Argument String slug, GraphQLContext ctx) {
        return read.findActiveBySlug(slug, lang(ctx));
    }

    @QueryMapping
    public ProductPage products(@Argument ProductFilter filter, @Argument Integer page, @Argument Integer pageSize, GraphQLContext ctx) {
        return ProductPage.of(storefront.nodes(filter, page, pageSize, lang(ctx)));
    }

    @QueryMapping
    public ProductPage search(@Argument String q, @Argument ProductSort sort, @Argument Integer page, @Argument Integer pageSize,
                              GraphQLContext ctx) {
        return ProductPage.of(storefront.searchNodes(q, sort == null ? null : sort.name(), page, pageSize, lang(ctx)));
    }

    @QueryMapping
    public List<CategoryView> categories(GraphQLContext ctx) {
        return categories.publicCategories(lang(ctx));
    }

    @QueryMapping
    public CategoryView category(@Argument String slug, GraphQLContext ctx) {
        try {
            return categories.publicCategory(slug, lang(ctx));
        } catch (ApiException e) {
            if (e.code() == ErrorCode.NOT_FOUND) return null;
            throw e;
        }
    }

    // ------------------------------------------------------------------ Product fields

    @SchemaMapping(typeName = "Product", field = "specs")
    public List<Spec> specs(ProductNode product) {
        if (product.specs() == null) return List.of();
        return product.specs().entrySet().stream()
                .map(e -> new Spec(e.getKey(), e.getValue() == null ? null : String.valueOf(e.getValue())))
                .toList();
    }

    @BatchMapping(typeName = "Product")
    public Map<ProductNode, List<VariantView>> variants(List<ProductNode> products) {
        Map<Long, List<VariantView>> byId = read.variants(ids(products));
        Map<Long, com.dailymarket.catalog.service.StockService.Stock> st = stock.stock(read.sizes(ids(products)));
        return byProduct(products, p -> byId.getOrDefault(p.pk(), List.of()).stream()
                .map(v -> v.withStock(st.getOrDefault(p.pk(), com.dailymarket.catalog.service.StockService.Stock.UNKNOWN).of(v.pk()))).toList());
    }

    @BatchMapping(typeName = "Product")
    public Map<ProductNode, List<OptionGroupView>> optionGroups(List<ProductNode> products, GraphQLContext ctx) {
        Map<Long, List<OptionGroupView>> byId = read.optionGroups(ids(products), lang(ctx));
        return byProduct(products, p -> byId.getOrDefault(p.pk(), List.of()));
    }

    @BatchMapping(typeName = "Product")
    public Map<ProductNode, List<String>> images(List<ProductNode> products, GraphQLContext ctx) {
        Map<Long, ProductReadService.ImageSet> byId = read.images(ids(products), lang(ctx));
        return byProduct(products, p -> byId.getOrDefault(p.pk(), ProductReadService.ImageSet.EMPTY).urls());
    }

    @BatchMapping(typeName = "Product")
    public Map<ProductNode, List<CutImage>> cutImages(List<ProductNode> products, GraphQLContext ctx) {
        Map<Long, ProductReadService.ImageSet> byId = read.images(ids(products), lang(ctx));
        return byProduct(products, p -> byId.getOrDefault(p.pk(), ProductReadService.ImageSet.EMPTY).cutImages().entrySet().stream()
                .map(e -> new CutImage(e.getKey(), e.getValue())).toList());
    }

    @BatchMapping(typeName = "Product")
    public Map<ProductNode, List<String>> tags(List<ProductNode> products) {
        Map<Long, List<String>> byId = read.tags(ids(products));
        return byProduct(products, p -> byId.getOrDefault(p.pk(), List.of()));
    }

    @BatchMapping(typeName = "Product")
    public Map<ProductNode, CategoryView> category(List<ProductNode> products, GraphQLContext ctx) {
        Map<Long, CategoryView> byId = categories.byIds(products.stream().map(ProductNode::categoryId).distinct().toList(), lang(ctx));
        Map<ProductNode, CategoryView> out = new LinkedHashMap<>();
        products.forEach(p -> { if (byId.get(p.categoryId()) != null) out.put(p, byId.get(p.categoryId())); });
        return out;
    }

    @BatchMapping(typeName = "Product")
    public Map<ProductNode, SubcategoryView> subcategory(List<ProductNode> products, GraphQLContext ctx) {
        Map<Long, SubcategoryView> byId = categories.subcategoriesByIds(
                products.stream().map(ProductNode::subcategoryId).distinct().toList(), lang(ctx));
        Map<ProductNode, SubcategoryView> out = new LinkedHashMap<>();
        products.forEach(p -> { if (byId.get(p.subcategoryId()) != null) out.put(p, byId.get(p.subcategoryId())); });
        return out;
    }

    /** One POST /internal/reviews/summaries for all products in the response (falls back to empty summaries). */
    @BatchMapping(typeName = "Product")
    public Map<ProductNode, GqlReviewSummary> reviewSummary(List<ProductNode> products) {
        Map<Long, ReviewSummary> byId = reviews.summaries(ids(products)).stream()
                .filter(s -> s.productId() != null)
                .collect(Collectors.toMap(ReviewSummary::productId, Function.identity(), (a, b) -> a));
        return byProduct(products, p -> GqlReviewSummary.of(byId.getOrDefault(p.pk(), ReviewSummary.empty(p.pk()))));
    }

    /** GET /internal/products/{id}/reviews?limit= (per product: the contract has no batch form). */
    @SchemaMapping(typeName = "Product", field = "reviews")
    public List<ReviewView> reviews(ProductNode product, @Argument Integer first) {
        int limit = first == null ? 5 : Math.max(1, Math.min(first, MAX_REVIEWS));
        return reviews.reviews(product.pk(), limit);
    }

    // ------------------------------------------------------------------ helpers

    static String lang(GraphQLContext ctx) {
        Object v = ctx == null ? null : ctx.get(GraphQlConfig.LANG);
        return v == null ? Lang.DEFAULT : v.toString();
    }

    private static List<Long> ids(List<ProductNode> products) {
        return products.stream().map(ProductNode::pk).filter(Objects::nonNull).distinct().toList();
    }

    private static <V> Map<ProductNode, V> byProduct(List<ProductNode> products, Function<ProductNode, V> f) {
        Map<ProductNode, V> out = new LinkedHashMap<>();
        for (ProductNode p : products) out.put(p, f.apply(p));
        return out;
    }
}
