package com.dailymarket.catalog.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.dailymarket.catalog.client.InventoryClient;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class StockServiceTest {

    @Test
    void packsCountUnitsAndWeighedSizesDivideTheGramsPool() {
        InventoryClient inventory = mock(InventoryClient.class);
        when(inventory.availability(anyList())).thenReturn(List.of(
                new InventoryClient.Availability(1L, 11L, "each", 4, true, false),
                new InventoryClient.Availability(1L, 12L, "each", 0, false, true),
                new InventoryClient.Availability(2L, 21L, "gram", 1700, true, false),
                new InventoryClient.Availability(2L, 22L, "gram", 1700, true, false)));
        Map<Long, StockService.Stock> s = new StockService(inventory).stock(List.of(
                new StockService.Size(1L, 11L, "small", null, false),
                new StockService.Size(1L, 12L, "large", null, false),
                new StockService.Size(2L, 21L, "500g", 500, true),
                new StockService.Size(2L, 22L, "1kg", 1000, true)));
        assertThat(s.get(1L).of(11L)).isEqualTo(4);
        assertThat(s.get(1L).total(false)).isEqualTo(4);
        assertThat(s.get(1L).inStock(true)).isTrue();
        assertThat(s.get(2L).of(21L)).isEqualTo(3);
        assertThat(s.get(2L).of(22L)).isEqualTo(1);
        assertThat(s.get(2L).total(true)).isEqualTo(3);
    }

    @Test
    void whenInventoryIsDownStockIsUnknownAndActiveSizesCountAsAvailable() {
        InventoryClient inventory = mock(InventoryClient.class);
        when(inventory.availability(anyList())).thenReturn(null);
        StockService.Stock s = new StockService(inventory).stock(List.of(new StockService.Size(1L, 11L, "a", null, false))).get(1L);
        assertThat(s.known()).isFalse();
        assertThat(s.of(11L)).isNull();
        assertThat(s.inStock(true)).isTrue();
    }
}
