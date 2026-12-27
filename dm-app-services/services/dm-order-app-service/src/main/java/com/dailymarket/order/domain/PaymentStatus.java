package com.dailymarket.order.domain;

import com.dailymarket.platform.persistence.jpa.DbEnum;
import com.fasterxml.jackson.annotation.JsonValue;

/** orders.payment_status (the order's view of its payment; dm-payment-app-service holds the ledger). */
public enum PaymentStatus implements DbEnum {
    UNPAID("unpaid"), PAID("paid"), COD_DUE("cod_due"), COD_COLLECTED("cod_collected"),
    PARTIALLY_REFUNDED("partially_refunded"), REFUNDED("refunded"), FAILED("failed");

    private final String dbValue;

    PaymentStatus(String dbValue) {
        this.dbValue = dbValue;
    }

    @Override
    @JsonValue
    public String dbValue() {
        return dbValue;
    }

    public static PaymentStatus of(String value) {
        return DbEnum.fromValue(PaymentStatus.class, value);
    }

    @jakarta.persistence.Converter(autoApply = true)
    public static class JpaConverter extends DbEnum.Converter<PaymentStatus> {
        public JpaConverter() {
            super(PaymentStatus.class);
        }
    }
}
