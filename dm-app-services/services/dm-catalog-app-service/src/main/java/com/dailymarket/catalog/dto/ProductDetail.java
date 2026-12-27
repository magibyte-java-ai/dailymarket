package com.dailymarket.catalog.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import lombok.Builder;

/**
 * catalog.product: the product page (frontend ProductDetail). {@code variants[].stock} comes from
 * dm-inventory-app-service; {@code stockAlert} is true when the logged-in customer asked to be told when it is back in
 * stock (false for guests; see StorefrontService). Promotion badges come from dm-pricing-app-service
 * (GET /promotions/automatic), not from this response.
 */
@Builder(toBuilder = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ProductDetail(
        String id, String name, String category, String subcategory, String image, String emoji, String tint,
        BigDecimal price, BigDecimal compareAt, String unitLabel, BigDecimal pricePer100g,
        boolean inStock, boolean isNew, BigDecimal rating, int reviewCount, boolean hasOptions,
        String description, List<String> images, Map<String, String> cutImages, List<String> tags,
        Map<String, Object> specs, Info info, List<VariantView> variants, List<OptionGroupView> optionGroups,
        String vendorId, boolean soldByWeight, Boolean stockAlert) {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Info(String nutrition, String served, String storage) {}
}