package com.dailymarket.loyalty.domain;

import com.dailymarket.platform.persistence.jpa.DbEnum;
import com.fasterxml.jackson.annotation.JsonValue;

/** referrals.status: joined → completed (first delivered order ≥ minimum) or rejected (first order below it). */
public enum ReferralStatus implements DbEnum {
    JOINED("joined"), COMPLETED("completed"), REJECTED("rejected");

    private final String dbValue;

    ReferralStatus(String v) {
        dbValue = v;
    }

    @JsonValue
    @Override
    public String dbValue() {
        return dbValue;
    }

    @jakarta.persistence.Converter(autoApply = true)
    public static class JpaConverter extends DbEnum.Converter<ReferralStatus> {
        public JpaConverter() {
            super(ReferralStatus.class);
        }
    }
}
