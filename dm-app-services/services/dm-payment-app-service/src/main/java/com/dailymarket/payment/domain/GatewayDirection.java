package com.dailymarket.payment.domain;

import com.dailymarket.platform.persistence.jpa.DbEnum;
import com.fasterxml.jackson.annotation.JsonValue;

public enum GatewayDirection implements DbEnum {
    OUTBOUND("outbound"),
    INBOUND("inbound");

    private final String dbValue;

    GatewayDirection(String dbValue) {
        this.dbValue = dbValue;
    }

    @JsonValue
    @Override
    public String dbValue() {
        return dbValue;
    }

    public static GatewayDirection of(String value) {
        return DbEnum.fromValue(GatewayDirection.class, value);
    }

    @jakarta.persistence.Converter(autoApply = true)
    public static class JpaConverter extends DbEnum.Converter<GatewayDirection> {
        public JpaConverter() {
            super(GatewayDirection.class);
        }
    }
}
