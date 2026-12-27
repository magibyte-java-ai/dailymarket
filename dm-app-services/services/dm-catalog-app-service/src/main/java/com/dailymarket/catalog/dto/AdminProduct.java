package com.dailymarket.catalog.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import lombok.Builder;

/**
 * A product as the admin editor reads it (frontend AdminProduct: GET /admin/products?ids=<slug>&detail=true and
 * the admin.products.save response). {@code variants} are the sizes on sale (for weighed products the expanded
 * 50 g steps); {@code weightPoints} the weights the admin priced. English texts at the top level, zh / ms in
 * {@code i18n} ("" when not translated).
 */
@Builder(toBuilder = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AdminProduct(
        String id, String name, Map<String, Translation> i18n, String description, String category, String subcategory,
        String emoji, List<String> tags, Map<String, Object> specs, Info info, List<String> images,
        Map<String, String> cutImages, boolean weighed, Integer maxOptions, List<WeightPoint> weightPoints,
        List<Variant> variants, BigDecimal compareAt, List<OptionGroup> optionGroups, boolean isNew, String status,
        boolean builtIn, String source, OffsetDateTime createdAt, OffsetDateTime updatedAt) {

    public record Translation(String name, String description) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Info(String nutrition, String served, String storage) {}

    /** {@code stock}: units from dm-inventory-app-service (0 when unknown). */
    public record Variant(String id, String label, Integer grams, BigDecimal price, BigDecimal compareAt, int stock, boolean active) {}

    public record WeightPoint(String id, int g, BigDecimal price, int stock) {}

    public record OptionGroup(String id, String label, String type, List<Choice> choices) {}

    public record Choice(String label, BigDecimal price) {}
}