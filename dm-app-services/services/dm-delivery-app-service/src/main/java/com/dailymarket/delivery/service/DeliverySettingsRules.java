package com.dailymarket.delivery.service;

import com.dailymarket.delivery.dto.DeliverySettingsDto;
import com.dailymarket.delivery.dto.DeliverySettingsDto.MethodDto;
import com.dailymarket.delivery.dto.DeliverySettingsDto.ZoneDto;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Admin › Delivery save checks (prototype admin-delivery.js, and the storefront's mock validateDelivery): same
 * field keys and messages, so the page shows the first message as its toast.
 */
public final class DeliverySettingsRules {

    private DeliverySettingsRules() {}

    /**
     * @param groupOf option id → its group ("delivery" or "collect"); unknown ids are reported (options are fixed)
     * @return field → message; empty when the settings can be saved
     */
    public static Map<String, String> validate(DeliverySettingsDto s, Function<String, String> groupOf) {
        Map<String, String> e = new LinkedHashMap<>();
        if (s.shipping() == null || s.zones() == null || s.special() == null) {
            e.put("settings", "Send the full delivery settings.");
            return e;
        }
        boolean deliveryOn = false;
        for (int i = 0; i < s.shipping().size(); i++) {
            MethodDto m = s.shipping().get(i);
            String label = m.label() == null ? "" : m.label().trim();
            String group = m.id() == null ? null : groupOf.apply(m.id());
            if (group == null) e.put("shipping." + i + ".id", "Unknown delivery option " + m.id() + ".");
            if (label.isEmpty()) e.put("shipping." + i + ".label", "Every option needs a name.");
            if (m.fee() == null || m.fee().signum() < 0) e.put("shipping." + i + ".fee", label + ": base fee must be 0 or more.");
            if (m.freeOver() != null && m.freeOver().signum() < 0) {
                e.put("shipping." + i + ".freeOver", label + ": free-over amount must be 0 or more.");
            }
            if (!Boolean.FALSE.equals(m.enabled()) && "delivery".equals(group)) deliveryOn = true;
        }
        if (!deliveryOn) e.put("shipping", "Keep at least one delivery option on.");

        Set<String> ids = new HashSet<>();
        for (int i = 0; i < s.zones().size(); i++) {
            ZoneDto z = s.zones().get(i);
            String id = z.id() == null ? "" : z.id().trim();
            if (id.isEmpty()) e.put("zones." + i + ".id", "Zone code is required.");
            else if (!ids.add(id.toLowerCase(Locale.ROOT))) e.put("zones." + i + ".id", "Zone " + id + " is listed twice.");
            if (z.name() == null || z.name().isBlank()) e.put("zones." + i + ".name", "Zone name is required.");
            if (z.ranges() == null || z.ranges().isEmpty()) e.put("zones." + i + ".ranges", "Add at least one postcode range.");
            else if (z.ranges().stream().anyMatch(r -> !validRange(r))) {
                e.put("zones." + i + ".ranges", "Postcode ranges must be 5-digit, start \u2264 end.");
            }
            if (z.days() == null || z.days().isEmpty() || z.days().stream().anyMatch(d -> d == null || d < 0 || d > 6)) {
                e.put("zones." + i + ".days", "Zone " + id + ": pick at least one delivery day.");
            }
            if (z.leadDays() == null || z.leadDays() < 0 || z.leadDays() > 7) {
                e.put("zones." + i + ".leadDays", "Zone " + id + ": days' notice must be 0\u20137.");
            }
            if (z.freeOver() != null && z.freeOver().signum() < 0) {
                e.put("zones." + i + ".freeOver", "Zone " + id + ": free delivery amount must be 0 or more.");
            }
            if (z.fees() != null) {
                for (Map.Entry<String, BigDecimal> f : z.fees().entrySet()) {
                    if (groupOf.apply(f.getKey()) == null) e.put("zones." + i + ".fees." + f.getKey(), "Unknown delivery option " + f.getKey() + ".");
                    else if (f.getValue() != null && f.getValue().signum() < 0) {
                        e.put("zones." + i + ".fees." + f.getKey(), "Zone " + id + ": prices must be 0 or more.");
                    }
                }
            }
        }
        String overlap = firstOverlap(s.zones());
        if (overlap != null) e.put("zones", overlap);

        if (s.windowDays() == null || s.windowDays() < 7 || s.windowDays() > 90) e.put("windowDays", "Book up to must be 7\u201390 days.");
        if (!hour(s.orderCutoffHour())) e.put("orderCutoffHour", "Choose an hour.");
        if (!hour(s.expressCutoffHour())) e.put("expressCutoffHour", "Choose an hour.");
        dates(s.holidays(), "holidays", e);
        dates(s.closures(), "closures", e);
        if (s.holidays() != null && s.closures() != null) {
            s.closures().keySet().stream().filter(s.holidays()::containsKey).findFirst()
                    .ifPresent(d -> e.put("closures", d + " is already a holiday."));
        }
        if (dupes(s.scheduledWindows())) e.put("scheduledWindows", "Windows must be unique and not empty.");
        if (dupes(s.special().slots())) e.put("special.slots", "Slots must be unique and not empty.");
        if (dupes(s.pickupSlots())) e.put("pickupSlots", "Pick-up times must be unique and not empty.");
        List<String> handling = s.special().handling() == null ? List.of()
                : s.special().handling().stream().map(h -> h == null || h.label() == null ? "" : h.label()).toList();
        if (dupes(handling)) e.put("special.handling", "Handling requests must be unique and not empty.");
        if (s.pickupStores() != null) {
            for (int i = 0; i < s.pickupStores().size(); i++) {
                DeliverySettingsDto.StoreDto st = s.pickupStores().get(i);
                if (st == null || blank(st.name()) || blank(st.address())) e.put("pickupStores." + i, "Store name and address are required.");
            }
        }
        if (s.slotCapacity() == null || s.slotCapacity() < 1 || s.slotCapacity() > 500) e.put("slotCapacity", "Orders per slot must be 1\u2013500.");
        Integer ahead = s.special().daysAhead();
        if (ahead == null || ahead < 1 || ahead > 60) e.put("special.daysAhead", "Special Delivery days ahead must be 1\u201360.");
        return e;
    }

    static boolean validRange(List<Integer> r) {
        return r != null && r.size() == 2 && r.get(0) != null && r.get(1) != null
                && r.get(0) >= 1000 && r.get(1) <= 99999 && r.get(0) <= r.get(1);
    }

    /** The first pair of ranges sharing postcodes, across zones and inside one zone (lib/zones overlapMessage). */
    static String firstOverlap(List<ZoneDto> zones) {
        record Flat(String id, int from, int to) {}
        List<Flat> flat = new ArrayList<>();
        for (ZoneDto z : zones) {
            if (z.ranges() == null) continue;
            for (List<Integer> r : z.ranges()) if (validRange(r)) flat.add(new Flat(z.id(), r.get(0), r.get(1)));
        }
        for (int i = 0; i < flat.size(); i++) {
            for (int j = i + 1; j < flat.size(); j++) {
                Flat x = flat.get(i);
                Flat y = flat.get(j);
                if (x.from() <= y.to() && y.from() <= x.to()) {
                    int from = Math.max(x.from(), y.from());
                    int to = Math.min(x.to(), y.to());
                    String span = from == to ? pad(from) : pad(from) + "\u2013" + pad(to);
                    return x.id().equals(y.id()) ? "Zone " + x.id() + " lists postcodes " + span + " twice."
                            : "Zones " + x.id() + " and " + y.id() + " both cover " + span + ".";
                }
            }
        }
        return null;
    }

    private static String pad(int n) {
        return String.format("%05d", n);
    }

    private static boolean hour(Integer h) {
        return h != null && h >= 0 && h <= 23;
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    private static void dates(Map<String, String> in, String field, Map<String, String> e) {
        if (in == null) return;
        for (Map.Entry<String, String> d : in.entrySet()) {
            try {
                if (!d.getKey().matches("^\\d{4}-\\d{2}-\\d{2}$")) throw new DateTimeParseException("", d.getKey(), 0);
                LocalDate.parse(d.getKey());
            } catch (DateTimeParseException ex) {
                e.put(field, "\u201c" + d.getKey() + "\u201d isn't a date.");
                continue;
            }
            if (blank(d.getValue())) e.put(field, d.getKey() + ": enter the reason shoppers will see.");
        }
    }

    /** True when a list has an empty entry or the same entry twice (case-insensitive). */
    static boolean dupes(List<String> list) {
        if (list == null) return false;
        Set<String> seen = new HashSet<>();
        for (String x : list) {
            if (x == null || x.isBlank() || !seen.add(x.trim().toLowerCase(Locale.ROOT))) return true;
        }
        return false;
    }
}
