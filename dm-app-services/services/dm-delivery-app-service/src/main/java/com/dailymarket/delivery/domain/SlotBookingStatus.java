package com.dailymarket.delivery.domain;

import com.dailymarket.platform.persistence.jpa.DbEnum;
import com.fasterxml.jackson.annotation.JsonValue;

public enum SlotBookingStatus implements DbEnum {
    HELD("held"), CONFIRMED("confirmed"), RELEASED("released");

    private final String dbValue;

    SlotBookingStatus(String dbValue) {
        this.dbValue = dbValue;
    }

    @JsonValue
    @Override
    public String dbValue() {
        return dbValue;
    }

    @jakarta.persistence.Converter(autoApply = true)
    public static class JpaConverter extends DbEnum.Converter<SlotBookingStatus> {
        public JpaConverter() {
            super(SlotBookingStatus.class);
        }
    }
}