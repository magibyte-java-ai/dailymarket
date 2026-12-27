package com.dailymarket.inventory.domain;

import com.dailymarket.platform.persistence.jpa.DbEnum;
import com.fasterxml.jackson.annotation.JsonValue;

/** stock_reservations.status. */
public enum ReservationStatus implements DbEnum {
    HELD("held"), COMMITTED("committed"), RELEASED("released");

    private final String dbValue;

    ReservationStatus(String dbValue) {
        this.dbValue = dbValue;
    }

    @JsonValue
    @Override
    public String dbValue() {
        return dbValue;
    }

    @jakarta.persistence.Converter(autoApply = true)
    public static class JpaConverter extends DbEnum.Converter<ReservationStatus> {
        public JpaConverter() {
            super(ReservationStatus.class);
        }
    }
}
