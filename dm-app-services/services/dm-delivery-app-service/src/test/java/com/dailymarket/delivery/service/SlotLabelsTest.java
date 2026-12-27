package com.dailymarket.delivery.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalTime;
import org.junit.jupiter.api.Test;

class SlotLabelsTest {

    @Test
    void parsesPrototypeLabels() {
        assertThat(SlotLabels.parse("Morning (9 am \u2013 1 pm)")).contains(new SlotLabels.Times(LocalTime.of(9, 0), LocalTime.of(13, 0)));
        assertThat(SlotLabels.parse("10am \u2013 12pm")).contains(new SlotLabels.Times(LocalTime.of(10, 0), LocalTime.of(12, 0)));
        assertThat(SlotLabels.parse("6 pm - 8 pm")).contains(new SlotLabels.Times(LocalTime.of(18, 0), LocalTime.of(20, 0)));
        assertThat(SlotLabels.parse("Evening")).isEmpty();
        assertThat(SlotLabels.parse("4 pm \u2013 2 pm")).isEmpty();
    }

    @Test
    void formatsWindows() {
        assertThat(SlotLabels.window(LocalTime.of(9, 0), LocalTime.of(13, 30))).isEqualTo("9 am \u2013 1:30 pm");
        assertThat(SlotLabels.format(LocalTime.of(12, 0))).isEqualTo("12 pm");
    }
}