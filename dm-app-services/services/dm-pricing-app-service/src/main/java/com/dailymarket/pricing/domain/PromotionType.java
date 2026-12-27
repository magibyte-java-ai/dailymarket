package com.dailymarket.pricing.domain;

import com.dailymarket.platform.persistence.jpa.DbEnum;
import com.fasterxml.jackson.annotation.JsonValue;

/** promotions.promotion_type. */
public enum PromotionType implements DbEnum {
    PERCENT("percent"), BXGY("bxgy"), THRESHOLD("threshold");

    private final String dbValue;

    PromotionType(String dbValue) {
        this.dbValue = dbValue;
    }

    @JsonValue
    @Override
    public String dbValue() {
        return dbValue;
    }

    @jakarta.persistence.Converter(autoApply = true)
    public static class JpaConverter extends DbEnum.Converter<PromotionType> {
        public JpaConverter() {
            super(PromotionType.class);
        }
    }
}
