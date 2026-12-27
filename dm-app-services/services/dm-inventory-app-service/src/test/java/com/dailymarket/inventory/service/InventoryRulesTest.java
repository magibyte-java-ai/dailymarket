package com.dailymarket.inventory.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.dailymarket.inventory.client.CatalogClient.Product;
import com.dailymarket.inventory.client.CatalogClient.Variant;
import com.dailymarket.inventory.domain.StockAvailability;
import com.dailymarket.inventory.dto.InventoryDtos.AdminInventoryRow;
import com.dailymarket.inventory.dto.InventoryDtos.VariantStock;
import com.dailymarket.inventory.repository.StockCommands.ProductTotals;
import com.dailymarket.platform.error.ApiException;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Inventory table rows, Set/+10 targets and the IN_STOCK rule (frontend admin-catalog.ts / stock.ts). */
class InventoryRulesTest {

    private static final Product PRAWNS = new Product(2L, "tiger-prawns", "Tiger Prawns", false, true,
            List.of(new Variant(21L, "500g", "500g pack", null), new Variant(22L, "1kg", "1kg pack", null)), "/img/prawns.jpg", "shellfish");
    private static final Product GROUPER = new Product(1L, "wild-grouper", "Wild Grouper", true, true,
            List.of(new Variant(11L, "500g", "500g", 500), new Variant(12L, "1kg", "1kg", 1000)), null, "fish");

    private static StockAvailability level(Long variantId, int available) {
        StockAvailability s = mock(StockAvailability.class);
        when(s.getVariantId()).thenReturn(variantId);
        when(s.getAvailableQuantity()).thenReturn(available);
        return s;
    }

    @Test
    void packSizesSumTheirStoresAndTheProductShowsTheBestStockedSize() {
        List<StockAvailability> rows = List.of(level(21L, 3), level(21L, 2), level(22L, 1));
        assertThat(AdminInventoryService.variantStocks(PRAWNS, rows)).containsExactly(
                new VariantStock("500g", "500g pack", 5, true), new VariantStock("1kg", "1kg pack", 1, true));
        AdminInventoryRow row = AdminInventoryService.row(new ProductTotals(2, false, 6, 0, 6, false, 4), PRAWNS, rows, 10);
        assertThat(row.productId()).isEqualTo("tiger-prawns");
        assertThat(row.stock()).isEqualTo(5);
        assertThat(row.lowStock()).isTrue();          // 0 < 5 ≤ 10
        assertThat(row.waiting()).isEqualTo(4);
        assertThat(row.category()).isEqualTo("shellfish");
        assertThat(AdminInventoryService.row(new ProductTotals(2, false, 6, 0, 6, false, 0), PRAWNS, rows, 4).lowStock()).isFalse();
    }

    @Test
    void weighedSizesCountPacksOfTheirWeightInTheGramsPool() {
        List<VariantStock> v = AdminInventoryService.variantStocks(GROUPER, List.of(level(null, 2600)));
        assertThat(v).extracting(VariantStock::stock).containsExactly(5, 2);
        AdminInventoryRow out = AdminInventoryService.row(new ProductTotals(1, true, 0, 0, 0, false, 0), GROUPER, List.of(level(null, 0)), 10);
        assertThat(out.stock()).isZero();
        assertThat(out.lowStock()).isFalse();         // out of stock is not "low"
    }

    @Test
    void setTargetsOneSizeOrEverySize() {
        assertThat(AdminInventoryService.targets(PRAWNS, "1kg")).containsExactly(new AdminInventoryService.Target(22L, "1kg", 1));
        assertThat(AdminInventoryService.targets(PRAWNS, "all")).extracting(AdminInventoryService.Target::variantId).containsExactly(21L, 22L);
        // weighed: one pool, counted in packs of the chosen (or smallest) weight
        assertThat(AdminInventoryService.targets(GROUPER, "1kg")).containsExactly(new AdminInventoryService.Target(null, "1kg", 1000));
        assertThat(AdminInventoryService.targets(GROUPER, null)).containsExactly(new AdminInventoryService.Target(null, "all", 500));
        assertThatThrownBy(() -> AdminInventoryService.targets(PRAWNS, "2kg"))
                .isInstanceOf(ApiException.class).hasMessageContaining("2kg");
    }

    @Test
    void notifyMeIsRefusedWhileTheProductCanBeBought() {
        assertThat(StockAlertService.inStock(List.of(level(21L, 0), level(22L, 1)), PRAWNS)).isTrue();
        assertThat(StockAlertService.inStock(List.of(level(21L, 0)), PRAWNS)).isFalse();
        assertThat(StockAlertService.inStock(List.of(level(null, 400)), GROUPER)).isFalse();   // less than the 500g size
        assertThat(StockAlertService.inStock(List.of(level(null, 500)), GROUPER)).isTrue();
        assertThat(StockAlertService.inStock(List.of(), PRAWNS)).isFalse();
    }
}
