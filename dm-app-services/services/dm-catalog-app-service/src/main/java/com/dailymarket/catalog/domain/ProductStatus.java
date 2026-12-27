package com.dailymarket.catalog.domain;

import com.dailymarket.platform.persistence.jpa.DbEnum;
import com.fasterxml.jackson.annotation.JsonValue;

/** products.status */
public enum ProductStatus implements DbEnum {
    DRAFT("draft"), ACTIVE("active"), ARCHIVED("archived");

    private final String dbValue;

    ProductStatus(String v) {
        dbValue = v;
    }

    @Override
    @JsonValue
    public String dbValue() {
        return dbValue;
    }

    public static ProductStatus parse(String value) {
        return value == null || value.isBlank() ? null : DbEnum.fromValue(ProductStatus.class, value.trim());
    }

    @jakarta.persistence.Converter(autoApply = true)
    public static class JpaConverter extends DbEnum.Converter<ProductStatus> {
        public JpaConverter() {
            super(ProductStatus.class);
        }
    }
}
