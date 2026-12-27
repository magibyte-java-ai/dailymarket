package com.dailymarket.catalog.graphql;

import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.dailymarket.catalog.client.ReviewClient;
import com.dailymarket.catalog.dto.CategoryView;
import com.dailymarket.catalog.dto.OptionGroupView;
import com.dailymarket.catalog.dto.ProductNode;
import com.dailymarket.catalog.dto.ReviewSummary;
import com.dailymarket.catalog.dto.VariantView;
import com.dailymarket.catalog.service.CategoryService;
import com.dailymarket.catalog.service.ProductReadService;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.graphql.GraphQlTest;
import org.springframework.graphql.test.tester.GraphQlTester;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@GraphQlTest(ProductGraphQlController.class)
class ProductGraphQlControllerTest {

    @Autowired GraphQlTester graphQl;
    @MockitoBean ProductReadService read;
    @MockitoBean CategoryService categories;
    @MockitoBean ReviewClient reviews;
    @MockitoBean com.dailymarket.catalog.service.StorefrontService storefront;
    @MockitoBean com.dailymarket.catalog.service.StockService stock;

    static final ProductNode GROUPER = ProductNode.builder().pk(1L).id("wild-grouper").name("Wild Grouper")
            .categoryId(10L).subcategoryId(20L).category("fish").subcategory("whole-fish")
            .price(new BigDecimal("39.00")).unitLabel("500 g").inStock(true).hasOptions(true)
            .specs(Map.of("Origin", "Local coast")).status("active").build();

    @Test
    void productQueryResolvesNestedFieldsInBatches() {
        when(read.findActiveBySlug("wild-grouper", "en")).thenReturn(GROUPER);
        when(read.variants(List.of(1L))).thenReturn(Map.of(1L, List.of(new VariantView(5L, "500g", "500 g", 500, new BigDecimal("39.00"), null, null, true, "WG-500"))));
        when(read.optionGroups(List.of(1L), "en")).thenReturn(Map.of(1L, List.of(new OptionGroupView("cutting", "Cutting Type", "single", true,
                List.of(new OptionGroupView.Choice("fillet", "Fillet", new BigDecimal("6.00")))))));
        when(read.tags(List.of(1L))).thenReturn(Map.of(1L, List.of("Wild Caught")));
        when(categories.byIds(List.of(10L), "en")).thenReturn(Map.of(10L, new CategoryView("fish", "Fish", null, null, List.of(), null, null, null, null)));
        when(reviews.summaries(List.of(1L))).thenReturn(List.of(new ReviewSummary(1L, 12, new BigDecimal("4.6"), Map.of("5", 8, "4", 4), 2)));
        when(reviews.reviews(1L, 3)).thenReturn(List.of());

        graphQl.document("""
                { product(slug: "wild-grouper") {
                    id name price specs { name value } tags category { id label }
                    variants { id price } optionGroups { id choices { id price } }
                    reviewSummary { count average distribution { stars count } } reviews(first: 3) { id } } }""")
                .execute()
                .path("product.id").entity(String.class).isEqualTo("wild-grouper")
                .path("product.variants[0].id").entity(String.class).isEqualTo("500g")
                .path("product.optionGroups[0].choices[0].price").entity(Double.class).isEqualTo(6.0)
                .path("product.category.label").entity(String.class).isEqualTo("Fish")
                .path("product.tags[0]").entity(String.class).isEqualTo("Wild Caught")
                .path("product.reviewSummary.count").entity(Integer.class).isEqualTo(12)
                .path("product.reviewSummary.distribution[0].count").entity(Integer.class).isEqualTo(8)
                .path("product.reviews").entityList(Object.class).hasSize(0);
        verify(reviews, times(1)).summaries(anyCollection());
    }

    @Test
    void reviewServiceDownStillReturnsTheProduct() {
        when(read.findActiveBySlug("wild-grouper", "en")).thenReturn(GROUPER);
        when(reviews.summaries(anyCollection())).thenReturn(List.of());   // ReviewClient fallback
        graphQl.document("{ product(slug: \"wild-grouper\") { name reviewSummary { count average } } }")
                .execute()
                .path("product.name").entity(String.class).isEqualTo("Wild Grouper")
                .path("product.reviewSummary.count").entity(Integer.class).isEqualTo(0);
    }

    @Test
    void missingProductIsNull() {
        graphQl.document("{ product(slug: \"nope\") { id } }").execute().path("product").valueIsNull();
    }
}