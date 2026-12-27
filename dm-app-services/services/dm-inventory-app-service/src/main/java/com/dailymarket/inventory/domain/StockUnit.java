package com.dailymarket.inventory.domain;

import com.dailymarket.platform.persistence.jpa.DbEnum;
import com.fasterxml.jackson.annotation.JsonValue;

/** stock_levels.unit: packs count units ("each"); weighed products keep one pool in grams. */
public enum StockUnit implements DbEnum {
    EACH("each"), GRAM("gram");

    private final String dbValue;

    StockUnit(String dbValue) {
        this.dbValue = dbValue;
    }

    @JsonValue
    @Override
    public String dbValue() {
        return dbValue;
    }

    @jakarta.persistence.Converter(autoApply = true)
    public static class JpaConverter extends DbEnum.Converter<StockUnit> {
        public JpaConverter() {
            super(StockUnit.class);
        }
    }
}
