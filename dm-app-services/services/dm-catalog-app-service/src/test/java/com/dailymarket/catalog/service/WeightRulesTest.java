package com.dailymarket.catalog.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class WeightRulesTest {

    private static WeightRules.Point pt(String id, int g, String price, int stock) {
        return new WeightRules.Point(id, g, new BigDecimal(price), stock);
    }

    @Test
    void onePricePointExpandsInto50gStepsAtItsRateRoundedTo10Sen() {
        List<WeightRules.Size> s = WeightRules.expand(List.of(pt(null, 500, "39.00", 12)), 4, Map.of());
        assertThat(s).extracting(WeightRules.Size::grams).containsExactly(500, 550, 600, 650);
        assertThat(s).extracting(WeightRules.Size::id).containsExactly("500g", "550g", "600g", "650g");
        // 39.00 / 500 g = 0.078 RM/g → 550 g = 42.90, 600 g = 46.80, 650 g = 50.70
        assertThat(s).extracting(x -> x.price().toPlainString()).containsExactly("39.00", "42.90", "46.80", "50.70");
        assertThat(s).extracting(WeightRules.Size::pricePoint).containsExactly(true, false, false, false);
        assertThat(s).allMatch(x -> x.stock() == 12);
        assertThat(s.get(1).label()).isEqualTo("550 g");
    }

    @Test
    void stepsBetweenPricePointsArePricedOnALineBetweenTheRates() {
        // 500 g RM40 (0.08/g) and 1 kg RM60 (0.06/g): 750 g at 0.07/g = 52.50; 1 kg keeps its price and stock
        List<WeightRules.Size> s = WeightRules.expand(List.of(pt(null, 1000, "60", 3), pt(null, 500, "40", 9)), 12, Map.of());
        assertThat(s).hasSize(12);
        WeightRules.Size w750 = s.stream().filter(x -> x.grams() == 750).findFirst().orElseThrow();
        assertThat(w750.price()).isEqualByComparingTo("52.50");
        assertThat(w750.stock()).isEqualTo(9);   // nearest priced weight at or below
        WeightRules.Size kg = s.stream().filter(x -> x.grams() == 1000).findFirst().orElseThrow();
        assertThat(kg.price()).isEqualByComparingTo("60.00");
        assertThat(kg.pricePoint()).isTrue();
        assertThat(kg.stock()).isEqualTo(3);
        assertThat(kg.label()).isEqualTo("1 kg");
        // past the last point its rate continues: 1.05 kg × 0.06 = 63.00
        assertThat(s.getLast().grams()).isEqualTo(1050);
        assertThat(s.getLast().price()).isEqualByComparingTo("63.00");
    }

    @Test
    void existingSizeIdsAreKeptByWeight() {
        List<WeightRules.Size> s = WeightRules.expand(List.of(pt(null, 500, "39", 1)), 2, Map.of(500, "half-kilo", 550, "w550"));
        assertThat(s).extracting(WeightRules.Size::id).containsExactly("half-kilo", "w550");
    }

    @Test
    void optionsAreCappedAt20AndDefaultTo20() {
        assertThat(WeightRules.expand(List.of(pt(null, 50, "5", 1)), 99, Map.of())).hasSize(20);
        assertThat(WeightRules.expand(List.of(pt(null, 50, "5", 1)), null, Map.of())).hasSize(20);
        assertThat(WeightRules.expand(List.of(), 3, Map.of())).isEmpty();
    }

    @Test
    void labels() {
        assertThat(WeightRules.label(950)).isEqualTo("950 g");
        assertThat(WeightRules.label(1250)).isEqualTo("1.25 kg");
        assertThat(WeightRules.label(1500)).isEqualTo("1.5 kg");
    }
}
