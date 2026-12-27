package com.dailymarket.delivery.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * DeliverySettings (GET and PUT /admin/delivery-settings), the shape Admin › Delivery edits. Every section of the page
 * saves on its own by sending the whole object with that section changed; the rules (and their messages) are checked
 * in DeliverySettingsService, field keys like the storefront's ("shipping.0.fee", "zones.1.days", "special.slots").
 */
public record DeliverySettingsDto(
        List<MethodDto> shipping,
        List<ZoneDto> zones,
        Integer windowDays,
        Integer orderCutoffHour,
        Integer expressCutoffHour,
        Map<String, String> holidays,
        Map<String, String> closures,
        List<String> scheduledWindows,
        SpecialDto special,
        List<StoreDto> pickupStores,
        List<String> pickupSlots,
        Integer slotCapacity) {

    /** group: delivery | collect (pickup). icon is fixed per option. */
    public record MethodDto(String id, String group, String icon, String label, String detail, BigDecimal fee,
                            BigDecimal freeOver, Boolean enabled) {}

    /** ranges: inclusive [from, to] pairs. fees: option id → fee, null (or missing) = not offered in the zone. */
    public record ZoneDto(String id, String name, String areas, List<List<Integer>> ranges, List<Integer> days,
                          Map<String, BigDecimal> fees, BigDecimal freeOver, Integer leadDays) {}

    public record SpecialDto(Integer daysAhead, List<String> slots, List<HandlingDto> handling) {}

    public record HandlingDto(String id, String label) {}

    public record StoreDto(String id, String name, String address, String hours) {}
}