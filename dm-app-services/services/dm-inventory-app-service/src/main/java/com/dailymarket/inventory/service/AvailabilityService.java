package com.dailymarket.inventory.service;

import com.dailymarket.inventory.domain.StockAvailability;
import com.dailymarket.inventory.domain.StockUnit;
import com.dailymarket.inventory.dto.InventoryDtos.Availability;
import com.dailymarket.inventory.dto.InventoryDtos.AvailabilityLine;
import com.dailymarket.inventory.repository.StockAvailabilityRepository;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** POST /internal/availability over the stock_availability view (all stores summed). */
@Service
public class AvailabilityService {

    private final StockAvailabilityRepository view;

    public AvailabilityService(StockAvailabilityRepository view) {
        this.view = view;
    }

    @Transactional(readOnly = true)
    public List<Availability> check(List<AvailabilityLine> lines) {
        var productIds = lines.stream().map(AvailabilityLine::productId).collect(Collectors.toSet());
        Map<Long, List<StockAvailability>> byProduct = view.findByProductIdIn(productIds).stream()
                .collect(Collectors.groupingBy(StockAvailability::getProductId));
        return lines.stream().map(l -> evaluate(l, byProduct.getOrDefault(l.productId(), List.of()))).toList();
    }

    /**
     * A pack variant uses its own rows (unit each); otherwise (weighed products, or a variant without its own row)
     * the product's grams pool, needing grams × quantity.
     */
    static Availability evaluate(AvailabilityLine l, List<StockAvailability> rows) {
        int qty = l.quantity() == null ? 0 : l.quantity();
        List<StockAvailability> own = l.variantId() == null ? List.of()
                : rows.stream().filter(r -> Objects.equals(r.getVariantId(), l.variantId())).toList();
        if (!own.isEmpty()) {
            int available = sum(own);
            return new Availability(l.productId(), l.variantId(), StockUnit.EACH.dbValue(), available,
                    available > 0 && available >= qty, own.stream().anyMatch(r -> Boolean.TRUE.equals(r.getLow())));
        }
        List<StockAvailability> pool = rows.stream().filter(r -> r.getVariantId() == null).toList();
        if (pool.isEmpty()) {
            return new Availability(l.productId(), l.variantId(), l.grams() != null ? "gram" : "each", 0, false, true);
        }
        int available = sum(pool);
        int need = l.grams() == null || l.grams() <= 0 ? qty : l.grams() * qty;
        return new Availability(l.productId(), l.variantId(), StockUnit.GRAM.dbValue(), available,
                available > 0 && available >= need, pool.stream().anyMatch(r -> Boolean.TRUE.equals(r.getLow())));
    }

    private static int sum(List<StockAvailability> rows) {
        return rows.stream().mapToInt(r -> Math.max(0, r.getAvailableQuantity() == null ? 0 : r.getAvailableQuantity())).sum();
    }
}
