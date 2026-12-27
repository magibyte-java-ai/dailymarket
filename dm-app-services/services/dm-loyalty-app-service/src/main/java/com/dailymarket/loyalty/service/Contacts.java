package com.dailymarket.loyalty.service;

import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/** E-mail / Malaysian mobile helpers for referral invites, and the caller's optional email/phone token claims. */
public final class Contacts {
    private Contacts() {}

    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]{2,}$");
    private static final Pattern MY_MOBILE = Pattern.compile("^01\\d{8,9}$");

    public static boolean isEmail(String s) {
        return s != null && EMAIL.matcher(s).matches();
    }

    /** "+60 12-345 6789", "60123456789", "123456789" → "0123456789"; null if it isn't a Malaysian mobile number. */
    public static String normalizeMyPhone(String raw) {
        if (raw == null) return null;
        String s = raw.replaceAll("[\\s-]", "");
        if (s.startsWith("+60")) s = "0" + s.substring(3);
        else if (s.startsWith("60")) s = "0" + s.substring(2);
        else if (s.startsWith("1")) s = "0" + s;
        return MY_MOBILE.matcher(s).matches() ? s : null;
    }

    /** The contact as stored: lower-case e-mail or normalised mobile; null if neither. */
    public static String normalize(String raw) {
        if (raw == null) return null;
        String t = raw.strip();
        if (isEmail(t)) return t.toLowerCase(Locale.ROOT);
        return normalizeMyPhone(t);
    }

    public static String callerEmail() {
        String e = claim("email");
        return e == null || e.isBlank() ? null : e.toLowerCase(Locale.ROOT);
    }

    public static String callerPhone() {
        String p = claim("phone");
        return normalizeMyPhone(p != null ? p : claim("phone_number"));
    }

    private static String claim(String name) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken t) {
            Object v = t.getToken().getClaims().get(name);
            return v == null ? null : v.toString();
        }
        return null;
    }
}
