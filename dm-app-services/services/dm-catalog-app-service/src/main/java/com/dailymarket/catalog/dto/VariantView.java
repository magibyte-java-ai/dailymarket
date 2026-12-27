package com.dailymarket.catalog.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;

/**
 * A sellable size (frontend Variant). id is the variant code ("500g"). {@code stock}: units from dm-inventory-app-service
 * (null when inventory is unavailable). {@code compareAt}: this size's was-price, or null. {@code pk} is internal.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record VariantView(@JsonIgnore Long pk, String id, String label, Integer grams, BigDecimal price, Integer stock,
                          BigDecimal compareAt, boolean pricePoint, String sku) {

    public VariantView withStock(Integer s) {
        return new VariantView(pk, id, label, grams, price, s, compareAt, pricePoint, sku);
    }
}