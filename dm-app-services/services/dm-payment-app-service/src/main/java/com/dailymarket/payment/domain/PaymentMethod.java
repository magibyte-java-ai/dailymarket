package com.dailymarket.payment.domain;

import com.dailymarket.platform.persistence.jpa.DbEnum;
import com.fasterxml.jackson.annotation.JsonValue;

public enum PaymentMethod implements DbEnum {
    FPX("fpx"),
    CARD("card"),
    EWALLET("ewallet"),
    COD("cod");

    private final String dbValue;

    PaymentMethod(String dbValue) {
        this.dbValue = dbValue;
    }

    @JsonValue
    @Override
    public String dbValue() {
        return dbValue;
    }

    public static PaymentMethod of(String value) {
        return DbEnum.fromValue(PaymentMethod.class, value);
    }

    @jakarta.persistence.Converter(autoApply = true)
    public static class JpaConverter extends DbEnum.Converter<PaymentMethod> {
        public JpaConverter() {
            super(PaymentMethod.class);
        }
    }
}
