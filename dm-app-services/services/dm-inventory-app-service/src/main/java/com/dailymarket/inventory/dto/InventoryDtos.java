package com.dailymarket.inventory.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.Builder;

/** Request and response records of dm-inventory-app-service. */
public final class InventoryDtos {

    private InventoryDtos() {}

    // ---- POST /internal/availability (CONVENTIONS §4)

    /** {@code grams} = grams per unit (weighed products are checked against their grams pool: grams × quantity). */
    public record AvailabilityRequest(@NotNull @Size(max = 500) @Valid List<AvailabilityLine> lines) {}

    public record AvailabilityLine(@NotNull Long productId, Long variantId, @NotNull @PositiveOrZero Integer quantity, Integer grams) {}

    /** {@code unit}: each | gram; {@code available} in that unit; {@code inStock} = enough for the requested quantity. */
    public record Availability(Long productId, Long variantId, String unit, int available, boolean inStock, boolean low) {}

    // ---- stock alerts

    public record StockAlertRequest(@Size(max = 4) List<@Pattern(regexp = "email|sms|whatsapp|push") String> channels) {}

    public record StockAlertView(String productId, boolean subscribed, List<String> channels) {}

    // ---- admin

    /**
     * admin.inventory.list row (frontend InventoryRow). {@code stock} = units available now (the best-stocked size, like
     * the prototype's stockOf); for weighed products a size's stock is how many packs of its weight the grams pool holds.
     * {@code lowStock} = 0 &lt; stock ≤ lowThreshold; {@code waiting} = customers with a back-in-stock alert.
     * Extensions: id (catalog id), unit (each | gram), available/onHand/reserved in that unit (all stores).
     */
    @Builder
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record AdminInventoryRow(String productId, String name, String image, String emoji, String category,
                                    boolean soldByWeight, int stock, boolean lowStock, long waiting, List<VariantStock> variants,
                                    Long id, String unit, int available, int onHand, int reserved) {}

    /** {@code id} = the size code (the API's variant id). */
    public record VariantStock(String id, String label, int stock, boolean active) {}

    /** Stat cards of the inventory page. */
    public record Counts(long products, long low, long out, long waiting) {}

    /** The admin table envelope: like ApiResponse.page, plus meta.lowThreshold and meta.counts (frontend InventoryMeta). */
    public record InventoryPage(List<AdminInventoryRow> data, Meta meta) {
        public record Meta(int page, int pageSize, long total, int lowThreshold, Counts counts) {}
    }

    /**
     * PATCH /admin/inventory/:productId (frontend InventoryUpdate {variantId, stock, reason}: "Set" and "+10").
     * {@code stock}: units available for sale for the size ({@code variantId} = size code), or for every size
     * ("all" / absent). Weighed products share one grams pool: {@code stock} packs of the size's weight (of the smallest
     * size for "all"). Extensions: {@code adjust} (± delta of on-hand in the level's unit, instead of stock),
     * {@code movementReason} receive|adjust|waste|count|return, {@code reference}, {@code store}, {@code lowStockThreshold}.
     */
    public record InventoryUpdateRequest(
            @Max(10_000_000) Integer stock,
            @Min(-10_000_000) @Max(10_000_000) Integer adjust,
            String variantId,
            @Size(max = 200) String reason,
            @Pattern(regexp = "receive|adjust|waste|count|return") String movementReason,
            @Size(max = 60) String reference,
            String store,
            @PositiveOrZero Integer lowStockThreshold) {}

    /** {@code stock} = the product's stock after the change, as in the list. */
    public record InventoryUpdateResult(String productId, int stock, int alertsSent, String variantId, String store) {}
}
