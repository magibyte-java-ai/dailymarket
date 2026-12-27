package com.dailymarket.payment.domain;

import com.dailymarket.platform.persistence.jpa.DbEnum;
import com.fasterxml.jackson.annotation.JsonValue;

public enum IntentStatus implements DbEnum {
    CREATED("created"),
    REDIRECTED("redirected"),
    AUTHORIZED("authorized"),
    PAID("paid"),
    PARTIALLY_REFUNDED("partially_refunded"),
    REFUNDED("refunded"),
    VOIDED("voided"),
    FAILED("failed"),
    COD_DUE("cod_due"),
    COD_COLLECTED("cod_collected");

    private final String dbValue;

    IntentStatus(String dbValue) {
        this.dbValue = dbValue;
    }

    @JsonValue
    @Override
    public String dbValue() {
        return dbValue;
    }

    public static IntentStatus of(String value) {
        return DbEnum.fromValue(IntentStatus.class, value);
    }

    @jakarta.persistence.Converter(autoApply = true)
    public static class JpaConverter extends DbEnum.Converter<IntentStatus> {
        public JpaConverter() {
            super(IntentStatus.class);
        }
    }
}
