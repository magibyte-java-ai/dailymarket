package com.dailymarket.delivery.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.dailymarket.delivery.domain.DeliveryMethod;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class FeeRulesTest {

    static DeliveryMethod method(String code, String group, String base, String freeOver) {
        DeliveryMethod m = new DeliveryMethod();
        m.setCode(code);
        m.setMethodGroup(group);
        m.setBaseFee(new BigDecimal(base));
        m.setFreeDeliveryThreshold(freeOver == null ? null : new BigDecimal(freeOver));
        m.setEnabled(true);
        return m;
    }

    private final DeliveryMethod standard = method("standard", "delivery", "12.00", "168.00");
    private final DeliveryMethod express = method("express", "delivery", "30.00", null);
    private final DeliveryMethod pickup = method("pickup", "collect", "0.00", null);

    @Test
    void zoneFeeAndZoneThresholdForNormalDeliveryOnly() {
        BigDecimal zoneA = new BigDecimal("120.00");
        assertThat(FeeRules.fee(standard, true, new BigDecimal("8.00"), zoneA, new BigDecimal("119.99"))).isEqualByComparingTo("8.00");
        assertThat(FeeRules.fee(standard, true, new BigDecimal("8.00"), zoneA, new BigDecimal("120.00"))).isEqualByComparingTo("0");
        assertThat(FeeRules.fee(express, true, new BigDecimal("18.00"), zoneA, new BigDecimal("500"))).isEqualByComparingTo("18.00");
        assertThat(FeeRules.freeOver(express, true, zoneA)).isNull();
    }

    @Test
    void notOfferedInZoneIsNull() {
        assertThat(FeeRules.fee(express, true, null, new BigDecimal("250"), BigDecimal.TEN)).isNull();
    }

    @Test
    void withoutZoneUsesBaseFeeAndMethodThreshold() {
        assertThat(FeeRules.fee(standard, false, null, null, new BigDecimal("100"))).isEqualByComparingTo("12.00");
        assertThat(FeeRules.fee(standard, false, null, null, new BigDecimal("168"))).isEqualByComparingTo("0");
        assertThat(FeeRules.fee(standard, false, null, null, null)).isEqualByComparingTo("12.00");
    }

    @Test
    void pickupIsFree() {
        assertThat(FeeRules.fee(pickup, true, null, null, BigDecimal.ONE)).isEqualByComparingTo("0");
        assertThat(FeeRules.freeOver(pickup, true, BigDecimal.TEN)).isNull();
    }
}