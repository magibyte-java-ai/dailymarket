package com.dailymarket.loyalty.domain;

import com.dailymarket.platform.persistence.jpa.DbEnum;
import com.fasterxml.jackson.annotation.JsonValue;

/** points_transactions.transaction_type. */
public enum PointsTxnType implements DbEnum {
    EARN("earn"), RELEASE("release"), REDEEM("redeem"), RESTORE("restore"), EXPIRE("expire"), ADJUST("adjust"), CANCEL("cancel");

    private final String dbValue;

    PointsTxnType(String v) {
        dbValue = v;
    }

    @JsonValue
    @Override
    public String dbValue() {
        return dbValue;
    }

    @jakarta.persistence.Converter(autoApply = true)
    public static class JpaConverter extends DbEnum.Converter<PointsTxnType> {
        public JpaConverter() {
            super(PointsTxnType.class);
        }
    }
}
