package com.dailymarket.payment.domain;

import com.dailymarket.platform.persistence.jpa.DbEnum;
import com.fasterxml.jackson.annotation.JsonValue;

public enum RefundDestination implements DbEnum {
    ORIGINAL("original"),
    WALLET("wallet");

    private final String dbValue;

    RefundDestination(String dbValue) {
        this.dbValue = dbValue;
    }

    @JsonValue
    @Override
    public String dbValue() {
        return dbValue;
    }

    public static RefundDestination of(String value) {
        return DbEnum.fromValue(RefundDestination.class, value);
    }

    @jakarta.persistence.Converter(autoApply = true)
    public static class JpaConverter extends DbEnum.Converter<RefundDestination> {
        public JpaConverter() {
            super(RefundDestination.class);
        }
    }
}
