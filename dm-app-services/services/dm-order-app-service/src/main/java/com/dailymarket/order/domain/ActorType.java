package com.dailymarket.order.domain;

import com.dailymarket.platform.persistence.jpa.DbEnum;
import com.fasterxml.jackson.annotation.JsonValue;

/** order_status_history.actor_type (API history[].by). */
public enum ActorType implements DbEnum {
    CUSTOMER("customer"), STAFF("staff"), SYSTEM("system"), DRIVER("driver");

    private final String dbValue;

    ActorType(String dbValue) {
        this.dbValue = dbValue;
    }

    @Override
    @JsonValue
    public String dbValue() {
        return dbValue;
    }

    @jakarta.persistence.Converter(autoApply = true)
    public static class JpaConverter extends DbEnum.Converter<ActorType> {
        public JpaConverter() {
            super(ActorType.class);
        }
    }
}
