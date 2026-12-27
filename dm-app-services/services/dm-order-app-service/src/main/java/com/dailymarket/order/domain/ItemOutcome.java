package com.dailymarket.order.domain;

import com.dailymarket.platform.persistence.jpa.DbEnum;
import com.fasterxml.jackson.annotation.JsonValue;

/** order_items.outcome after packing. The API spells "as-ordered"; the database "as_ordered". */
public enum ItemOutcome implements DbEnum {
    PENDING("pending"), AS_ORDERED("as_ordered"), SUBSTITUTED("substituted"), UNAVAILABLE("unavailable");

    private final String dbValue;

    ItemOutcome(String dbValue) {
        this.dbValue = dbValue;
    }

    @Override
    public String dbValue() {
        return dbValue;
    }

    @JsonValue
    public String apiValue() {
        return dbValue.replace('_', '-');
    }

    public static ItemOutcome ofApi(String value) {
        return DbEnum.fromValue(ItemOutcome.class, value.trim().replace('-', '_'));
    }

    @jakarta.persistence.Converter(autoApply = true)
    public static class JpaConverter extends DbEnum.Converter<ItemOutcome> {
        public JpaConverter() {
            super(ItemOutcome.class);
        }
    }
}
