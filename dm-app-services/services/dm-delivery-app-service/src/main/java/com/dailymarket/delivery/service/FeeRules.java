package com.dailymarket.delivery.service;

import com.dailymarket.delivery.domain.DeliveryMethod;
import java.math.BigDecimal;

/**
 * Pure fee rules (prototype/js/delivery.js): pickup is free; with a known zone the zone's fee applies (no fee row =
 * not offered) and the zone's free-delivery threshold applies to Normal Delivery only; without a zone the method's
 * base fee and threshold apply.
 */
public final class FeeRules {

    private FeeRules() {}

    /** The free-over threshold shown for a method, or null. */
    public static BigDecimal freeOver(DeliveryMethod method, boolean zoneKnown, BigDecimal zoneThreshold) {
        if (method.isCollect()) return null;
        if (!zoneKnown) return method.getFreeDeliveryThreshold();
        return DeliveryMethod.STANDARD.equals(method.getCode()) ? zoneThreshold : null;
    }

    /**
     * @param zoneFee the zone's fee for this method (null if the zone doesn't offer it); ignored when !zoneKnown
     * @param subtotal basket value, or null when unknown (no free-delivery check)
     * @return the fee, or null when the method isn't offered
     */
    public static BigDecimal fee(DeliveryMethod method, boolean zoneKnown, BigDecimal zoneFee, BigDecimal zoneThreshold, BigDecimal subtotal) {
        if (method.isCollect()) return BigDecimal.ZERO.setScale(2);
        BigDecimal base = zoneKnown ? zoneFee : method.getBaseFee();
        if (base == null) return null;
        BigDecimal freeOver = freeOver(method, zoneKnown, zoneThreshold);
        if (freeOver != null && subtotal != null && subtotal.compareTo(freeOver) >= 0) return BigDecimal.ZERO.setScale(2);
        return base.setScale(2);
    }
}