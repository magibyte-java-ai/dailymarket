package com.dailymarket.pricing.controller;

import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.security.CurrentUser;

/** Staff permission keys of the back office (prototype roles): promotions and coupons need {@code marketing}. */
final class Permissions {

    static final String MARKETING = "marketing";

    private Permissions() {}

    /** 403 when the staff token's {@code perms} claim lacks the key ("*" grants all; no claim = full admin). */
    static void require(CurrentUser user, String permission) {
        if (!user.can(permission)) throw ApiException.forbidden("You don't have access to " + permission + ".");
    }
}
