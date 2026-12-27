package com.dailymarket.order.domain;

import com.dailymarket.platform.security.CurrentUser;

/** Who made a change (history.by). */
public record Actor(ActorType type, Long id, String name) {

    public static final Actor SYSTEM = new Actor(ActorType.SYSTEM, null, "DailyMarket");

    public static Actor staff(CurrentUser user) {
        return new Actor(ActorType.STAFF, user.userId(), user.displayName());
    }

    public static Actor customer(CurrentUser user) {
        return user.isAuthenticated() ? new Actor(ActorType.CUSTOMER, user.userId(), user.name()) : new Actor(ActorType.CUSTOMER, null, "guest");
    }

    public static Actor driver(String name) {
        return new Actor(ActorType.DRIVER, null, name);
    }
}
