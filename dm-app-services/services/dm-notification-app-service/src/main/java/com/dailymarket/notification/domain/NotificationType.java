package com.dailymarket.notification.domain;

import com.dailymarket.platform.persistence.jpa.DbEnum;
import com.fasterxml.jackson.annotation.JsonValue;

/** notifications.notification_type. Each type maps to a preference topic (order, promo, stock). */
public enum NotificationType implements DbEnum {
    ORDER("order", Topic.ORDER),
    PROMO("promo", Topic.PROMO),
    STOCK("stock", Topic.STOCK),
    WALLET("wallet", Topic.ORDER),
    REVIEW("review", Topic.ORDER);

    private final String dbValue;
    private final Topic topic;

    NotificationType(String dbValue, Topic topic) {
        this.dbValue = dbValue;
        this.topic = topic;
    }

    @JsonValue
    @Override
    public String dbValue() {
        return dbValue;
    }

    /** The preference topic that decides the channels (wallet and review notices follow the "order" preferences). */
    public Topic topic() {
        return topic;
    }

    public static NotificationType of(String value) {
        return DbEnum.fromValue(NotificationType.class, value);
    }

    /** "order.packed" → ORDER, "stock.back" → STOCK, "wallet.credit" → WALLET; anything else → ORDER. */
    public static NotificationType fromTemplateCode(String code) {
        if (code == null) return ORDER;
        String prefix = code.contains(".") ? code.substring(0, code.indexOf('.')) : code;
        for (NotificationType t : values()) {
            if (t.dbValue.equalsIgnoreCase(prefix)) return t;
        }
        return switch (prefix.toLowerCase()) {
            case "referral", "refund_wallet" -> WALLET;
            case "user", "marketing" -> PROMO;
            default -> ORDER;
        };
    }

    @jakarta.persistence.Converter(autoApply = true)
    public static class JpaConverter extends DbEnum.Converter<NotificationType> {
        public JpaConverter() {
            super(NotificationType.class);
        }
    }
}
