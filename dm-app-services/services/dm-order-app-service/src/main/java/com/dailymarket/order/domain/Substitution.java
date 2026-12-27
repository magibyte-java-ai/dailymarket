package com.dailymarket.order.domain;

import com.dailymarket.platform.persistence.jpa.DbEnum;
import com.fasterxml.jackson.annotation.JsonValue;

/** substitution_preference: what to do when an item is unavailable. */
public enum Substitution implements DbEnum {
    SIMILAR("similar"), CALL("call"), REFUND("refund");

    private final String dbValue;

    Substitution(String dbValue) {
        this.dbValue = dbValue;
    }

    @Override
    @JsonValue
    public String dbValue() {
        return dbValue;
    }

    public static Substitution of(String value, Substitution fallback) {
        if (value == null || value.isBlank()) return fallback;
        return DbEnum.fromValue(Substitution.class, value.trim());
    }

    @jakarta.persistence.Converter(autoApply = true)
    public static class JpaConverter extends DbEnum.Converter<Substitution> {
        public JpaConverter() {
            super(Substitution.class);
        }
    }
}
