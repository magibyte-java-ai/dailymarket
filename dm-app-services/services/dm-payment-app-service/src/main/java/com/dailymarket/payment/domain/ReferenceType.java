package com.dailymarket.payment.domain;

import com.dailymarket.platform.persistence.jpa.DbEnum;
import com.fasterxml.jackson.annotation.JsonValue;

public enum ReferenceType implements DbEnum {
    ORDER("order"),
    ADJUSTMENT("adjustment"),
    CLAIM("claim"),
    CANCELLATION("cancellation"),
    MANUAL("manual");

    private final String dbValue;

    ReferenceType(String dbValue) {
        this.dbValue = dbValue;
    }

    @JsonValue
    @Override
    public String dbValue() {
        return dbValue;
    }

    public static ReferenceType of(String value) {
        return DbEnum.fromValue(ReferenceType.class, value);
    }

    @jakarta.persistence.Converter(autoApply = true)
    public static class JpaConverter extends DbEnum.Converter<ReferenceType> {
        public JpaConverter() {
            super(ReferenceType.class);
        }
    }
}
