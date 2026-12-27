package com.dailymarket.catalog.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.dailymarket.catalog.dto.ProductInput;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ProductRulesTest {

    static final Map<String, Set<String>> TREE = Map.of("fish", Set.of("whole-fish", "fillets"));

    private static ProductInput product(boolean weighed, Integer maxOptions, BigDecimal compareAt, ProductInput.VariantInput... vs) {
        return new ProductInput(null, "Wild Grouper", null, null, "fish", "whole-fish", null, List.of(), Map.of(), null,
                List.of("https://cdn.test/products/a.webp"), Map.of(), weighed, maxOptions, List.of(vs), compareAt, List.of(), false, "active");
    }

    private static ProductInput.VariantInput w(int g, String price, int stock) {
        return new ProductInput.VariantInput(null, null, g, new BigDecimal(price), null, stock, null);
    }

    private static ProductInput.VariantInput f(String label, String price, int stock) {
        return new ProductInput.VariantInput(null, label, null, new BigDecimal(price), null, stock, true);
    }

    @Test
    void validWeighedProductPasses() {
        assertThat(ProductRules.validate(product(true, 20, new BigDecimal("44"), w(500, "39", 5), w(1000, "72", 2)), TREE, true)).isEmpty();
    }

    @Test
    void weightsMustBe50gStepsInsideTheOptionRange() {
        Map<String, String> e = ProductRules.validate(product(true, 4, null, w(500, "39", 5), w(525, "40", 1), w(1000, "72", 1)), TREE, true);
        assertThat(e).containsEntry("variants.1.grams", "Weight 2: use 50 g steps (50–10,000 g).")
                .containsEntry("variants.2.grams", "Weight 3: the last option is 650 g. Increase the number of options or lower this weight.");
        assertThat(ProductRules.validate(product(true, 21, null, w(500, "39", 5)), TREE, true)).containsEntry("maxOptions", "Options must be 1–20.");
        assertThat(ProductRules.validate(product(true, 5, null, w(500, "39", 5), w(500, "41", 1)), TREE, true))
                .containsEntry("variants.1.grams", "Weight 2: 500 g is already listed.");
    }

    @Test
    void compareAtMustBeAboveTheFirstSize() {
        assertThat(ProductRules.validate(product(true, 20, new BigDecimal("39"), w(500, "39", 5)), TREE, true))
                .containsEntry("compareAt", "Compare-at price must be higher than the first size's price.");
    }

    @Test
    void fixedSizesNeedDifferentLabelsAndCategoryMustExist() {
        ProductInput p = new ProductInput(null, "Kampung Eggs", null, null, "meat", "x", null, null, null, null, List.of(), null,
                false, null, List.of(f("10 pcs", "8.5", 4), f("10 PCS", "9", 1)), null, null, false, null);
        Map<String, String> e = ProductRules.validate(p, TREE, true);
        assertThat(e).containsEntry("category", "Choose a category.")
                .containsEntry("images", "Add at least one product photo.")
                .containsEntry("variants.1.label", "Each size needs a different label.");
        assertThat(ProductRules.validate(p, TREE, false)).doesNotContainKey("images");
    }

    @Test
    void weighedSizesAreExpandedAndKeepTheirIds() {
        List<ProductRules.Size> sizes = ProductRules.sizes(product(true, 3, null, w(500, "39", 5)), Map.of(550, "old-550"));
        assertThat(sizes).extracting(ProductRules.Size::code).containsExactly("500g", "old-550", "600g");
        assertThat(sizes.getFirst().pricePoint()).isTrue();
        assertThat(sizes.get(1).pricePoint()).isFalse();
    }

    @Test
    void fixedSizeIdsComeFromTheLabel() {
        List<ProductRules.Size> sizes = ProductRules.sizes(product(false, null, null, f("Small (600 g)", "12.4", 3), f("Large", "20", 0)), Map.of());
        assertThat(sizes).extracting(ProductRules.Size::code).containsExactly("small-600-g", "large");
        assertThat(sizes.getFirst().grams()).isNull();
    }

    @Test
    void slugsAndUniqueIds() {
        assertThat(ProductRules.slugify("Fresh Pomfret | Ikan Bawal", 48)).isEqualTo("fresh-pomfret-ikan-bawal");
        assertThat(ProductRules.uniqueId("Fish Balls", Set.of("fish-balls", "fish-balls-2")::contains, "x")).isEqualTo("fish-balls-3");
        assertThat(ProductRules.uniqueId("鱼", s -> false, "category")).isEqualTo("category");
    }
}
