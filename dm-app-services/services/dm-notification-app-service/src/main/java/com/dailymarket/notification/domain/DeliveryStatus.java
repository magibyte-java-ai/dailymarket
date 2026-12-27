package com.dailymarket.notification.domain;

import com.dailymarket.platform.persistence.jpa.DbEnum;
import com.fasterxml.jackson.annotation.JsonValue;

public enum DeliveryStatus implements DbEnum {
    QUEUED("queued"), SENT("sent"), DELIVERED("delivered"), FAILED("failed"), SUPPRESSED("suppressed");

    private final String dbValue;

    DeliveryStatus(String dbValue) {
        this.dbValue = dbValue;
    }

    @JsonValue
    @Override
    public String dbValue() {
        return dbValue;
    }

    @jakarta.persistence.Converter(autoApply = true)
    public static class JpaConverter extends DbEnum.Converter<DeliveryStatus> {
        public JpaConverter() {
            super(DeliveryStatus.class);
        }
    }
}
