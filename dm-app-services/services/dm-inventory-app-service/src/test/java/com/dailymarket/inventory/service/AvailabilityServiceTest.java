package com.dailymarket.inventory.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.dailymarket.inventory.domain.StockAvailability;
import com.dailymarket.inventory.domain.StockUnit;
import com.dailymarket.inventory.dto.InventoryDtos.AvailabilityLine;
import java.util.List;
import org.junit.jupiter.api.Test;

class AvailabilityServiceTest {

    private static StockAvailability row(Long variantId, StockUnit unit, int available, boolean low) {
        StockAvailability r = mock(StockAvailability.class);
        when(r.getVariantId()).thenReturn(variantId);
        when(r.getUnit()).thenReturn(unit);
        when(r.getAvailableQuantity()).thenReturn(available);
        when(r.getLow()).thenReturn(low);
        return r;
    }

    @Test
    void packVariantSumsItsStores() {
        var rows = List.of(row(5L, StockUnit.EACH, 10, false), row(5L, StockUnit.EACH, 8, false), row(6L, StockUnit.EACH, 3, true));
        var a = AvailabilityService.evaluate(new AvailabilityLine(4L, 5L, 2, null), rows);
        assertThat(a.unit()).isEqualTo("each");
        assertThat(a.available()).isEqualTo(18);
        assertThat(a.inStock()).isTrue();
        assertThat(a.low()).isFalse();
    }

    @Test
    void weighedProductUsesTheGramsPool() {
        var rows = List.of(row(null, StockUnit.GRAM, 6000, false), row(null, StockUnit.GRAM, 3000, false));
        var ok = AvailabilityService.evaluate(new AvailabilityLine(1L, 1L, 2, 500), rows);
        assertThat(ok.unit()).isEqualTo("gram");
        assertThat(ok.available()).isEqualTo(9000);
        assertThat(ok.inStock()).isTrue();
        var tooMuch = AvailabilityService.evaluate(new AvailabilityLine(1L, 1L, 20, 500), rows);
        assertThat(tooMuch.inStock()).isFalse();
    }

    @Test
    void negativeOrMissingStockIsOutOfStock() {
        assertThat(AvailabilityService.evaluate(new AvailabilityLine(9L, 9L, 1, null), List.of()).inStock()).isFalse();
        var zero = AvailabilityService.evaluate(new AvailabilityLine(4L, 5L, 1, null), List.of(row(5L, StockUnit.EACH, 0, true)));
        assertThat(zero.inStock()).isFalse();
        assertThat(zero.low()).isTrue();
    }
}
