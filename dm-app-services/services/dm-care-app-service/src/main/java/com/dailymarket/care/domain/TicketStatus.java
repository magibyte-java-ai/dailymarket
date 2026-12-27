package com.dailymarket.care.domain;

import com.dailymarket.platform.persistence.jpa.DbEnum;
import com.fasterxml.jackson.annotation.JsonValue;

public enum TicketStatus implements DbEnum {
    NEW("new"), IN_PROGRESS("in_progress"), CLOSED("closed");

    private final String dbValue;

    TicketStatus(String dbValue) {
        this.dbValue = dbValue;
    }

    @JsonValue
    @Override
    public String dbValue() {
        return dbValue;
    }

    @jakarta.persistence.Converter(autoApply = true)
    public static class JpaConverter extends DbEnum.Converter<TicketStatus> {
        public JpaConverter() {
            super(TicketStatus.class);
        }
    }
}