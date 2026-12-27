package com.dailymarket.payment.domain;

import com.dailymarket.platform.persistence.jpa.DbEnum;
import com.fasterxml.jackson.annotation.JsonValue;

public enum TransactionType implements DbEnum {
    AUTHORIZE("authorize"),
    CAPTURE("capture"),
    VOID("void"),
    REFUND("refund"),
    COD_COLLECT("cod_collect"),
    CHARGEBACK("chargeback");

    private final String dbValue;

    TransactionType(String dbValue) {
        this.dbValue = dbValue;
    }

    @JsonValue
    @Override
    public String dbValue() {
        return dbValue;
    }

    public static TransactionType of(String value) {
        return DbEnum.fromValue(TransactionType.class, value);
    }

    @jakarta.persistence.Converter(autoApply = true)
    public static class JpaConverter extends DbEnum.Converter<TransactionType> {
        public JpaConverter() {
            super(TransactionType.class);
        }
    }
}
