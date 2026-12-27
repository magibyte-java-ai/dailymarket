package com.dailymarket.pricing.domain;

import com.dailymarket.platform.persistence.jpa.DbEnum;
import com.fasterxml.jackson.annotation.JsonValue;

/** coupons.discount_type. */
public enum DiscountType implements DbEnum {
    PERCENT("percent"), FIXED("fixed"), FREESHIP("freeship");

    private final String dbValue;

    DiscountType(String dbValue) {
        this.dbValue = dbValue;
    }

    @JsonValue
    @Override
    public String dbValue() {
        return dbValue;
    }

    @jakarta.persistence.Converter(autoApply = true)
    public static class JpaConverter extends DbEnum.Converter<DiscountType> {
        public JpaConverter() {
            super(DiscountType.class);
        }
    }
}
