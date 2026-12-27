package com.dailymarket.customer.domain;

import com.dailymarket.platform.persistence.jpa.DbEnum;
import com.fasterxml.jackson.annotation.JsonValue;

public enum SubstitutionPreference implements DbEnum {
    SIMILAR("similar"), CALL("call"), REFUND("refund");

    private final String dbValue;

    SubstitutionPreference(String v) {
        dbValue = v;
    }

    @JsonValue
    @Override
    public String dbValue() {
        return dbValue;
    }

    /** Fully qualified: inside a DbEnum, the simple name "Converter" means DbEnum.Converter. */
    @jakarta.persistence.Converter(autoApply = true)
    public static class JpaConverter extends DbEnum.Converter<SubstitutionPreference> {
        public JpaConverter() {
            super(SubstitutionPreference.class);
        }
    }
}
