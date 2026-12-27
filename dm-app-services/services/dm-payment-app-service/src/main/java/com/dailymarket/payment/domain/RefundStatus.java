package com.dailymarket.payment.domain;

import com.dailymarket.platform.persistence.jpa.DbEnum;
import com.fasterxml.jackson.annotation.JsonValue;

public enum RefundStatus implements DbEnum {
    PROCESSING("processing"),
    COMPLETED("completed"),
    FAILED("failed");

    private final String dbValue;

    RefundStatus(String dbValue) {
        this.dbValue = dbValue;
    }

    @JsonValue
    @Override
    public String dbValue() {
        return dbValue;
    }

    public static RefundStatus of(String value) {
        return DbEnum.fromValue(RefundStatus.class, value);
    }

    @jakarta.persistence.Converter(autoApply = true)
    public static class JpaConverter extends DbEnum.Converter<RefundStatus> {
        public JpaConverter() {
            super(RefundStatus.class);
        }
    }
}
