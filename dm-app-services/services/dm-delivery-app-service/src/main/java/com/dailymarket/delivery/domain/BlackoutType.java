package com.dailymarket.delivery.domain;

import com.dailymarket.platform.persistence.jpa.DbEnum;
import com.fasterxml.jackson.annotation.JsonValue;

public enum BlackoutType implements DbEnum {
    HOLIDAY("holiday"), CLOSURE("closure");

    private final String dbValue;

    BlackoutType(String dbValue) {
        this.dbValue = dbValue;
    }

    @JsonValue
    @Override
    public String dbValue() {
        return dbValue;
    }

    @jakarta.persistence.Converter(autoApply = true)
    public static class JpaConverter extends DbEnum.Converter<BlackoutType> {
        public JpaConverter() {
            super(BlackoutType.class);
        }
    }
}