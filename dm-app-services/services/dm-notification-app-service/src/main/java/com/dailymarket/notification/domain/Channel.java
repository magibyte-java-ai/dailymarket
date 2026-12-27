package com.dailymarket.notification.domain;

import com.dailymarket.platform.persistence.jpa.DbEnum;
import com.fasterxml.jackson.annotation.JsonValue;

/** Delivery channels (notification_deliveries.channel, customer_channel_preferences.channel). In-app is the notification row itself. */
public enum Channel implements DbEnum {
    PUSH("push"), EMAIL("email"), SMS("sms"), WHATSAPP("whatsapp");

    private final String dbValue;

    Channel(String dbValue) {
        this.dbValue = dbValue;
    }

    @JsonValue
    @Override
    public String dbValue() {
        return dbValue;
    }

    public static Channel of(String value) {
        return DbEnum.fromValue(Channel.class, value);
    }

    @jakarta.persistence.Converter(autoApply = true)
    public static class JpaConverter extends DbEnum.Converter<Channel> {
        public JpaConverter() {
            super(Channel.class);
        }
    }
}
