package com.dailymarket.catalog.dto;

import java.math.BigDecimal;
import java.util.List;

/** Option group on a product, with this product's prices. */
public record OptionGroupView(String id, String label, String type, boolean isCut, List<Choice> choices) {
    public record Choice(String id, String label, BigDecimal price) {}
}