package com.dailymarket.payment.domain;

import com.dailymarket.platform.persistence.jpa.DbEnum;
import com.fasterxml.jackson.annotation.JsonValue;

public enum GatewayMessageType implements DbEnum {
    REDIRECT("redirect"),
    CALLBACK("callback"),
    BACKEND_POST("backend_post"),
    REQUERY("requery"),
    REFUND("refund");

    private final String dbValue;

    GatewayMessageType(String dbValue) {
        this.dbValue = dbValue;
    }

    @JsonValue
    @Override
    public String dbValue() {
        return dbValue;
    }

    public static GatewayMessageType of(String value) {
        return DbEnum.fromValue(GatewayMessageType.class, value);
    }

    @jakarta.persistence.Converter(autoApply = true)
    public static class JpaConverter extends DbEnum.Converter<GatewayMessageType> {
        public JpaConverter() {
            super(GatewayMessageType.class);
        }
    }
}
