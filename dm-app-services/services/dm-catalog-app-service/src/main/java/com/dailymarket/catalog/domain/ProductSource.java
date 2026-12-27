package com.dailymarket.catalog.domain;

import com.dailymarket.platform.persistence.jpa.DbEnum;
import com.fasterxml.jackson.annotation.JsonValue;

/** products.source: demo products can be edited (they become "edited") but never deleted. */
public enum ProductSource implements DbEnum {
    DEMO("demo"), EDITED("edited"), ADDED("added"), IMPORTED("imported");

    private final String dbValue;

    ProductSource(String v) {
        dbValue = v;
    }

    @Override
    @JsonValue
    public String dbValue() {
        return dbValue;
    }

    public static ProductSource parse(String value) {
        return value == null || value.isBlank() ? null : DbEnum.fromValue(ProductSource.class, value.trim());
    }

    @jakarta.persistence.Converter(autoApply = true)
    public static class JpaConverter extends DbEnum.Converter<ProductSource> {
        public JpaConverter() {
            super(ProductSource.class);
        }
    }
}
