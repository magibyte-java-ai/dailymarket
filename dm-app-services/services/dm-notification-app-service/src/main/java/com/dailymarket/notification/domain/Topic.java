package com.dailymarket.notification.domain;

import com.dailymarket.platform.persistence.jpa.DbEnum;
import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Set;

/** customer_channel_preferences.topic, with the channels enabled when the customer has not chosen yet. */
public enum Topic implements DbEnum {
    // the web app's defaults (DEFAULT_NOTIFICATION_PREFS): order e-mail + WhatsApp + push; promo and stock e-mail + push
    ORDER("order", Set.of(Channel.PUSH, Channel.EMAIL, Channel.WHATSAPP)),
    PROMO("promo", Set.of(Channel.PUSH, Channel.EMAIL)),
    STOCK("stock", Set.of(Channel.PUSH, Channel.EMAIL));

    private final String dbValue;
    private final Set<Channel> defaults;

    Topic(String dbValue, Set<Channel> defaults) {
        this.dbValue = dbValue;
        this.defaults = defaults;
    }

    @JsonValue
    @Override
    public String dbValue() {
        return dbValue;
    }

    public boolean enabledByDefault(Channel channel) {
        return defaults.contains(channel);
    }

    @jakarta.persistence.Converter(autoApply = true)
    public static class JpaConverter extends DbEnum.Converter<Topic> {
        public JpaConverter() {
            super(Topic.class);
        }
    }
}
