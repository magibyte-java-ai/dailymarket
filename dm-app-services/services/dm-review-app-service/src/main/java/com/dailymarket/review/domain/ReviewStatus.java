package com.dailymarket.review.domain;

import com.dailymarket.platform.persistence.jpa.DbEnum;
import com.fasterxml.jackson.annotation.JsonValue;

public enum ReviewStatus implements DbEnum {
    PUBLISHED("published"), HIDDEN("hidden");

    private final String dbValue;

    ReviewStatus(String dbValue) {
        this.dbValue = dbValue;
    }

    @JsonValue
    @Override
    public String dbValue() {
        return dbValue;
    }

    @jakarta.persistence.Converter(autoApply = true)
    public static class JpaConverter extends DbEnum.Converter<ReviewStatus> {
        public JpaConverter() {
            super(ReviewStatus.class);
        }
    }
}