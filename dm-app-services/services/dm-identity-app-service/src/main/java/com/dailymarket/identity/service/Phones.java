package com.dailymarket.identity.service;

import com.dailymarket.platform.error.ApiException;
import java.util.regex.Pattern;

/** Malaysian mobile numbers in E.164 (users.phone CHECK: ^\+60[0-9]{8,10}$). */
public final class Phones {

    private static final Pattern E164_MY = Pattern.compile("^\\+60[0-9]{8,10}$");

    private Phones() {}

    /** "012-345 6789", "60123456789" and "+60123456789" all become "+60123456789"; anything else is 400. */
    public static String normalise(String raw) {
        String p = raw == null ? "" : raw.replaceAll("[\\s\\-().]", "");
        if (p.startsWith("+")) {
            // already international
        } else if (p.startsWith("60")) {
            p = "+" + p;
        } else if (p.startsWith("0")) {
            p = "+6" + p;
        }
        if (!E164_MY.matcher(p).matches()) {
            throw ApiException.validation("phone", "Enter a valid Malaysian mobile number");
        }
        return p;
    }
}
