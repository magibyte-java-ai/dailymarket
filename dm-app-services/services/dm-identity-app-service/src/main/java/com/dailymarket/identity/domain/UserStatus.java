package com.dailymarket.identity.domain;

import com.dailymarket.platform.persistence.jpa.DbEnum;
import com.fasterxml.jackson.annotation.JsonValue;

public enum UserStatus implements DbEnum {
    ACTIVE("active"), BLOCKED("blocked"), DELETED("deleted");

    private final String dbValue;

    UserStatus(String dbValue) {
        this.dbValue = dbValue;
    }

    @JsonValue
    @Override
    public String dbValue() {
        return dbValue;
    }

    // fully qualified: inside a DbEnum, a bare "Converter" resolves to DbEnum.Converter
    @jakarta.persistence.Converter(autoApply = true)
    public static class JpaConverter extends DbEnum.Converter<UserStatus> {
        public JpaConverter() {
            super(UserStatus.class);
        }
    }
}
