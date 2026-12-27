package com.dailymarket.order.domain;

import com.dailymarket.platform.persistence.jpa.DbEnum;
import com.fasterxml.jackson.annotation.JsonValue;

/** orders.status. The allowed moves are in {@link OrderStateMachine}. */
public enum OrderStatus implements DbEnum {
    PENDING_PAYMENT("pending_payment"),
    ORDERED("ordered"),
    CONFIRMED("confirmed"),
    PACKED("packed"),
    IN_TRANSIT("in_transit"),
    DELIVERED("delivered"),
    CANCELED("canceled");

    private final String dbValue;

    OrderStatus(String dbValue) {
        this.dbValue = dbValue;
    }

    @Override
    @JsonValue
    public String dbValue() {
        return dbValue;
    }

    public static OrderStatus of(String value) {
        return DbEnum.fromValue(OrderStatus.class, value);
    }

    @jakarta.persistence.Converter(autoApply = true)
    public static class JpaConverter extends DbEnum.Converter<OrderStatus> {
        public JpaConverter() {
            super(OrderStatus.class);
        }
    }
}
