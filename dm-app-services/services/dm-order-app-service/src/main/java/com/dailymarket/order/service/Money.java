package com.dailymarket.order.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** MYR amounts: always scale 2, HALF_UP. */
public final class Money {

    public static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);

    private Money() {}

    public static BigDecimal of(BigDecimal v) {
        return v == null ? ZERO : v.setScale(2, RoundingMode.HALF_UP);
    }

    public static BigDecimal of(String v) {
        return of(new BigDecimal(v));
    }

    public static BigDecimal nz(BigDecimal v) {
        return v == null ? ZERO : v;
    }

    public static BigDecimal max0(BigDecimal v) {
        return v.signum() < 0 ? ZERO : of(v);
    }

    public static BigDecimal min(BigDecimal a, BigDecimal b) {
        return a.compareTo(b) <= 0 ? a : b;
    }

    public static boolean same(BigDecimal a, BigDecimal b) {
        return of(a).compareTo(of(b)) == 0;
    }
}
