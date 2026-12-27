package com.dailymarket.order.domain;

import com.dailymarket.platform.persistence.jpa.DbEnum;
import com.fasterxml.jackson.annotation.JsonValue;

/** orders.payment_method. */
public enum PaymentMethod implements DbEnum {
    FPX("fpx"), CARD("card"), EWALLET("ewallet"), COD("cod");

    private final String dbValue;

    PaymentMethod(String dbValue) {
        this.dbValue = dbValue;
    }

    @Override
    @JsonValue
    public String dbValue() {
        return dbValue;
    }

    /** Captured when the shopper pays (FPX, e-wallet); cards are authorised first and captured after packing. */
    public boolean capturedAtPayment() {
        return this == FPX || this == EWALLET;
    }

    @jakarta.persistence.Converter(autoApply = true)
    public static class JpaConverter extends DbEnum.Converter<PaymentMethod> {
        public JpaConverter() {
            super(PaymentMethod.class);
        }
    }
}
