package com.dailymarket.delivery.service;

import com.dailymarket.delivery.domain.BlackoutDate;
import com.dailymarket.delivery.domain.DeliveryMethod;
import com.dailymarket.delivery.domain.DeliverySettings;
import com.dailymarket.delivery.domain.DeliveryZone;
import com.dailymarket.delivery.domain.PickupStore;
import com.dailymarket.delivery.domain.SlotCapacity;
import com.dailymarket.delivery.domain.TimeSlot;
import com.dailymarket.delivery.domain.ZoneDay;
import com.dailymarket.delivery.repository.BlackoutDateRepository;
import com.dailymarket.delivery.repository.DeliveryMethodRepository;
import com.dailymarket.delivery.repository.DeliverySettingsRepository;
import com.dailymarket.delivery.repository.DeliveryZoneRepository;
import com.dailymarket.delivery.repository.SlotCapacityRepository;
import com.dailymarket.delivery.repository.TimeSlotRepository;
import com.dailymarket.delivery.repository.ZoneDayRepository;
import com.dailymarket.platform.error.ApiException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** Shared look-ups for the delivery rules (settings, calendar, zones, slots and their remaining capacity). */
@Component
public class DeliveryLookup {

    private final DeliverySettingsRepository settings;
    private final DeliveryMethodRepository methods;
    private final DeliveryZoneRepository zones;
    private final ZoneDayRepository zoneDays;
    private final BlackoutDateRepository blackouts;
    private final TimeSlotRepository timeSlots;
    private final SlotCapacityRepository capacities;
    private final Clock clock;

    public DeliveryLookup(DeliverySettingsRepository settings, DeliveryMethodRepository methods, DeliveryZoneRepository zones,
                          ZoneDayRepository zoneDays, BlackoutDateRepository blackouts, TimeSlotRepository timeSlots,
                          SlotCapacityRepository capacities, Clock clock) {
        this.settings = settings;
        this.methods = methods;
        this.zones = zones;
        this.zoneDays = zoneDays;
        this.blackouts = blackouts;
        this.timeSlots = timeSlots;
        this.capacities = capacities;
        this.clock = clock;
    }

    public DeliverySettings settings() {
        return settings.findById(DeliverySettings.ID).orElseGet(() -> {
            DeliverySettings s = new DeliverySettings();
            s.setId(DeliverySettings.ID);
            s.setTimezone("Asia/Kuala_Lumpur");
            s.setBookingWindowDays((short) 45);
            s.setOrderCutoffHour((short) 14);
            s.setExpressCutoffHour((short) 16);
            s.setSpecialDaysAhead((short) 7);
            return s;
        });
    }

    public ZoneId timezone() {
        return ZoneId.of(settings().getTimezone());
    }

    public DeliveryCalendar calendar() {
        DeliverySettings s = settings();
        ZonedDateTime now = ZonedDateTime.now(clock.withZone(ZoneId.of(s.getTimezone())));
        LocalDate today = now.toLocalDate();
        Map<LocalDate, String> closed = new HashMap<>();
        for (BlackoutDate b : blackouts.findByBlackoutDateBetweenOrderByBlackoutDateAsc(today.minusDays(1), today.plusDays(s.getBookingWindowDays() + 1L))) {
            closed.put(b.getBlackoutDate(), b.getReason());
        }
        return new DeliveryCalendar(now, s.getBookingWindowDays(), s.getOrderCutoffHour(), s.getExpressCutoffHour(), closed);
    }

    public DeliveryMethod method(String code) {
        if (code == null || code.isBlank()) throw ApiException.validation("method", "Choose a delivery option");
        return methods.findByCode(code.trim())
                .orElseThrow(() -> ApiException.validation("method", "Unknown delivery option " + code));
    }

    public static int postcode(String postcode) {
        if (postcode == null || !postcode.trim().matches("^[0-9]{5}$")) {
            throw ApiException.validation("postcode", "Postcode should be 5 digits");
        }
        return Integer.parseInt(postcode.trim());
    }

    public Optional<DeliveryZone> zoneFor(String postcode) {
        return zones.findActiveByPostcode(postcode(postcode));
    }

    public Set<Integer> days(Long zoneId) {
        return zoneDays.findByZoneId(zoneId).stream().map(d -> (int) d.getWeekday()).collect(Collectors.toSet());
    }

    public List<TimeSlot> activeSlots(DeliveryMethod method) {
        return timeSlots.findByDeliveryMethodIdAndActiveTrueOrderBySortOrderAsc(method.getId());
    }

    /** Slot code = the slot's label (as the prototype sends it); its numeric id is accepted too. */
    public Optional<TimeSlot> slot(DeliveryMethod method, String slotCode) {
        if (slotCode == null || slotCode.isBlank()) return Optional.empty();
        Optional<TimeSlot> byLabel = timeSlots.findByDeliveryMethodIdAndLabel(method.getId(), slotCode.trim());
        if (byLabel.isPresent()) return byLabel;
        if (slotCode.trim().matches("^[0-9]{1,18}$")) {
            return timeSlots.findById(Long.parseLong(slotCode.trim())).filter(t -> t.getDeliveryMethodId().equals(method.getId()));
        }
        return Optional.empty();
    }

    /** Places left per slot id on a day (default capacity when no capacity row exists yet). */
    public Map<Long, Integer> remaining(Long zoneId, LocalDate date, List<TimeSlot> slots) {
        Map<Long, SlotCapacity> rows = capacities.findByZoneIdAndDeliveryDate(zoneId, date).stream()
                .collect(Collectors.toMap(SlotCapacity::getTimeSlotId, c -> c, (a, b) -> a));
        Map<Long, Integer> out = new HashMap<>();
        for (TimeSlot t : slots) {
            SlotCapacity c = rows.get(t.getId());
            out.put(t.getId(), c == null ? t.getDefaultCapacity() : Math.max(0, c.getCapacity() - c.getBookedCount()));
        }
        return out;
    }

    /** Days in [from, to] on which every active slot is fully booked. */
    public Set<LocalDate> fullDays(Long zoneId, LocalDate from, LocalDate to, List<TimeSlot> slots) {
        if (slots.isEmpty()) return Set.of();
        Set<Long> ids = slots.stream().map(TimeSlot::getId).collect(Collectors.toSet());
        Map<LocalDate, List<SlotCapacity>> byDay = capacities.findByZoneIdAndDeliveryDateBetween(zoneId, from, to).stream()
                .filter(c -> ids.contains(c.getTimeSlotId()))
                .collect(Collectors.groupingBy(SlotCapacity::getDeliveryDate));
        return byDay.entrySet().stream()
                .filter(e -> e.getValue().size() == ids.size() && e.getValue().stream().allMatch(SlotCapacity::isFull))
                .map(Map.Entry::getKey).collect(Collectors.toSet());
    }

    /** Pickup slots are counted in the zone of the store's postcode. */
    public Optional<DeliveryZone> zoneOf(PickupStore store) {
        return store.postcode().flatMap(this::zoneFor);
    }

    public List<ZoneDay> allDays() {
        return zoneDays.findAll();
    }
}