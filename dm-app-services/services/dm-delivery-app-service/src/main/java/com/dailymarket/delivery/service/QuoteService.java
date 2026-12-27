package com.dailymarket.delivery.service;

import com.dailymarket.delivery.config.DeliveryProperties;
import com.dailymarket.delivery.domain.DeliveryMethod;
import com.dailymarket.delivery.domain.DeliveryZone;
import com.dailymarket.delivery.domain.PickupStore;
import com.dailymarket.delivery.domain.TimeSlot;
import com.dailymarket.delivery.domain.ZoneDeliveryOption;
import com.dailymarket.delivery.domain.ZoneMethodFee;
import com.dailymarket.delivery.dto.CalendarResponse;
import com.dailymarket.delivery.dto.FeeRequest;
import com.dailymarket.delivery.dto.FeeResponse;
import com.dailymarket.delivery.dto.MethodOption;
import com.dailymarket.delivery.dto.PickupStoresResponse;
import com.dailymarket.delivery.dto.QuoteResponse;
import com.dailymarket.delivery.dto.SlotView;
import com.dailymarket.delivery.dto.ZoneRef;
import com.dailymarket.delivery.mapper.DeliveryMapper;
import com.dailymarket.delivery.repository.DeliveryMethodRepository;
import com.dailymarket.delivery.repository.DeliveryZoneRepository;
import com.dailymarket.delivery.repository.PickupStoreRepository;
import com.dailymarket.delivery.repository.ZoneDeliveryOptionRepository;
import com.dailymarket.delivery.repository.ZoneMethodFeeRepository;
import com.dailymarket.platform.error.ApiException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** delivery.quote / calendar / slots / pickupStores and the internal fee check. */
@Service
@Transactional(readOnly = true)
public class QuoteService {

    /** prototype: toLocaleDateString("en-MY", { weekday: "short", day: "numeric", month: "short" }) = "Tue, 22 Dec". */
    static final DateTimeFormatter NOTE_DATE = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH);
    private static final String DOT = " \u00b7 ";
    private static final Map<String, String> ICONS = Map.of(
            DeliveryMethod.STANDARD, "\uD83D\uDE9A", DeliveryMethod.EXPRESS, "\u26A1", DeliveryMethod.SCHEDULED, "\uD83D\uDCC5",
            DeliveryMethod.SPECIAL, "\u2B50", DeliveryMethod.PICKUP, "\uD83C\uDFEA");

    private final DeliveryLookup lookup;
    private final DeliveryMethodRepository methods;
    private final ZoneDeliveryOptionRepository options;
    private final ZoneMethodFeeRepository zoneFees;
    private final DeliveryZoneRepository zones;
    private final PickupStoreRepository stores;
    private final LocationService locations;
    private final DeliveryMapper mapper;
    private final DeliveryProperties props;

    public QuoteService(DeliveryLookup lookup, DeliveryMethodRepository methods, ZoneDeliveryOptionRepository options,
                        ZoneMethodFeeRepository zoneFees, DeliveryZoneRepository zones, PickupStoreRepository stores, LocationService locations,
                        DeliveryMapper mapper, DeliveryProperties props) {
        this.lookup = lookup;
        this.methods = methods;
        this.options = options;
        this.zoneFees = zoneFees;
        this.zones = zones;
        this.stores = stores;
        this.locations = locations;
        this.mapper = mapper;
        this.props = props;
    }

    /** The emoji shown next to a method (fixed per method code, like the prototype's seed). */
    public static String icon(String methodCode) {
        return methodCode == null ? null : ICONS.get(methodCode.toLowerCase(Locale.ROOT));
    }

    /** Storefront group: the schema's "collect" is "pickup" at checkout. */
    public static String group(DeliveryMethod m) {
        return m.isCollect() ? "pickup" : "delivery";
    }

    static ApiException outOfArea(String postcode) {
        return ApiException.businessRule("OUT_OF_AREA", "We don't deliver to " + postcode + " yet.");
    }

    // ---------------------------------------------------------------- quote

    /**
     * delivery.quote. No postcode: every enabled option with its default fee ("From RM12.00"), none bookable for
     * delivery. With a postcode: the zone's fees, free-delivery threshold (Normal Delivery only) and each option's
     * availability note. Disabled options are hidden.
     */
    public QuoteResponse quote(String postcode, BigDecimal subtotal) {
        String pc = postcode == null ? "" : postcode.trim();
        List<DeliveryMethod> enabled = methods.findAllByOrderBySortOrderAsc().stream().filter(DeliveryMethod::isEnabled).toList();
        List<PickupStore> open = stores.findByActiveTrueOrderByNameAsc();
        if (pc.isEmpty()) {
            return QuoteResponse.withoutPostcode(enabled.stream().map(m -> m.isCollect() ? pickupOption(m, open, m.getBaseFee())
                    : new MethodOption(m.getCode(), m.getName(), group(m), m.getBaseFee(), m.getBaseFee(), false,
                            m.getFreeDeliveryThreshold(), "Enter your postcode first", icon(m.getCode()), m.getDescription())).toList());
        }
        DeliveryLookup.postcode(pc);
        DeliveryZone zone = lookup.zoneFor(pc).orElseThrow(() -> outOfArea(pc));
        Map<Long, BigDecimal> fees = feesOf(zone);
        Set<Integer> days = lookup.days(zone.getId());
        int lead = lead(zone);
        DeliveryCalendar cal = lookup.calendar();
        LocalDate next = nextAvailable(cal, lead, days, zone.getName(), Set.of());

        List<MethodOption> out = new ArrayList<>();
        for (DeliveryMethod m : enabled) {
            if (m.isCollect()) {
                out.add(pickupOption(m, open, fees.get(m.getId())));
                continue;
            }
            BigDecimal zoneFee = fees.get(m.getId());
            if (zoneFee == null) {
                out.add(new MethodOption(m.getCode(), m.getName(), "delivery", m.getBaseFee(), null, false, null,
                        "Not offered in " + zone.getName(), icon(m.getCode()), m.getDescription()));
                continue;
            }
            BigDecimal threshold = zone.getFreeDeliveryThreshold();
            BigDecimal fee = FeeRules.fee(m, true, zoneFee, threshold, subtotal);
            BigDecimal freeOver = FeeRules.freeOver(m, true, threshold);
            boolean available;
            String note;
            switch (m.getCode().toLowerCase(Locale.ROOT)) {
                case DeliveryMethod.EXPRESS -> {
                    DeliveryCalendar.DayState today = cal.express(days);
                    available = today.available();
                    note = today.reason();
                }
                case DeliveryMethod.SCHEDULED, DeliveryMethod.SPECIAL -> {
                    if (lookup.activeSlots(m).isEmpty()) {
                        available = false;
                        note = "No time slots available right now";
                    } else {
                        available = true;
                        note = "Select your preferred date" + DOT + "next free " + NOTE_DATE.format(next == null ? cal.today() : next);
                    }
                }
                default -> {
                    available = next != null;
                    note = next == null ? "No delivery dates available" : "Arrives " + NOTE_DATE.format(next) + ", 9 am \u2013 6 pm";
                }
            }
            out.add(new MethodOption(m.getCode(), m.getName(), "delivery", fee, zoneFee.setScale(2), available, freeOver, note,
                    icon(m.getCode()), m.getDescription()));
        }
        return new QuoteResponse(pc, ref(zone), zone.getAreas(), sorted(days), lead, zone.getFreeDeliveryThreshold(),
                cal.orderCutoffHour(), next, out);
    }

    private MethodOption pickupOption(DeliveryMethod m, List<PickupStore> open, BigDecimal baseFee) {
        return new MethodOption(m.getCode(), m.getName(), "pickup", BigDecimal.ZERO.setScale(2), baseFee, !open.isEmpty(),
                m.getFreeDeliveryThreshold(), open.stream().map(PickupStore::getName).collect(Collectors.joining(DOT)),
                icon(m.getCode()), m.getDescription());
    }

    private Map<Long, BigDecimal> feesOf(DeliveryZone zone) {
        Map<Long, BigDecimal> out = new HashMap<>();
        for (ZoneMethodFee f : zoneFees.findByZoneId(zone.getId())) out.put(f.getDeliveryMethodId(), f.getFee());
        return out;
    }

    private static int lead(DeliveryZone zone) {
        return zone == null || zone.getLeadDays() == null ? 0 : zone.getLeadDays();
    }

    private static ZoneRef ref(DeliveryZone zone) {
        return zone == null ? null : new ZoneRef(zone.getCode(), zone.getName());
    }

    private static List<Integer> sorted(Set<Integer> days) {
        return days == null ? List.of() : days.stream().sorted().toList();
    }

    /** First day from today a dated delivery can arrive (notice, cut-off, window, blackouts, weekdays, fully booked). */
    static LocalDate nextAvailable(DeliveryCalendar cal, int lead, Set<Integer> days, String zoneName, Set<LocalDate> full) {
        for (LocalDate d = cal.today(); !d.isAfter(cal.lastBookable()); d = d.plusDays(1)) {
            if (cal.dayState(d, DeliveryMethod.STANDARD, lead, days, zoneName).available() && !full.contains(d)) return d;
        }
        return null;
    }

    // ---------------------------------------------------------------- calendar and slots

    /** Where a method is delivered or collected: the zone (and its weekdays) of the postcode or the pickup store. */
    private record Target(DeliveryZone zone, Set<Integer> days) {
        int lead() {
            return QuoteService.lead(zone);
        }

        String zoneName() {
            return zone == null ? null : zone.getName();
        }
    }

    private Target target(DeliveryMethod m, String postcode, String storeCode) {
        if (m.isCollect()) {
            PickupStore store = storeCode == null || storeCode.isBlank()
                    ? stores.findByActiveTrueOrderByNameAsc().stream().findFirst().orElse(null)
                    : stores.findByCode(storeCode).filter(PickupStore::isActive)
                        .orElseThrow(() -> ApiException.validation("store", "Unknown pickup store " + storeCode));
            DeliveryZone zone = store == null ? null : lookup.zoneOf(store).orElse(null);
            return new Target(zone, null);
        }
        String pc = postcode == null ? "" : postcode.trim();
        DeliveryLookup.postcode(pc);
        DeliveryZone zone = lookup.zoneFor(pc).orElseThrow(() -> outOfArea(pc));
        return new Target(zone, lookup.days(zone.getId()));
    }

    /**
     * delivery.calendar. Every method books inside the same window (windowDays, Special Delivery included). A day
     * with every slot of the method fully booked is "full".
     */
    public CalendarResponse calendar(String postcode, String methodCode, String month, String storeCode) {
        DeliveryMethod m = enabled(methodCode == null || methodCode.isBlank() ? DeliveryMethod.SCHEDULED : methodCode);
        Target t = target(m, postcode, storeCode);
        DeliveryCalendar cal = lookup.calendar();
        YearMonth ym;
        try {
            ym = month == null || !month.matches("^\\d{4}-\\d{2}$") ? YearMonth.from(cal.today()) : YearMonth.parse(month);
        } catch (DateTimeParseException e) {
            ym = YearMonth.from(cal.today());
        }
        List<TimeSlot> slots = m.isSlotted() ? lookup.activeSlots(m) : List.of();
        LocalDate from = ym.atDay(1).isBefore(cal.today()) ? ym.atDay(1) : cal.today();
        LocalDate to = ym.atEndOfMonth().isAfter(cal.lastBookable()) ? ym.atEndOfMonth() : cal.lastBookable();
        Set<LocalDate> full = t.zone() == null ? Set.of() : lookup.fullDays(t.zone().getId(), from, to, slots);
        List<CalendarResponse.Day> days = new ArrayList<>();
        for (LocalDate d = ym.atDay(1); !d.isAfter(ym.atEndOfMonth()); d = d.plusDays(1)) {
            DeliveryCalendar.DayState s = cal.dayState(d, m.getCode(), t.lead(), t.days(), t.zoneName());
            if (s.available() && full.contains(d)) s = new DeliveryCalendar.DayState(DeliveryCalendar.FULL, "All slots fully booked");
            days.add(new CalendarResponse.Day(d, s.state(), s.reason()));
        }
        LocalDate firstBookable = null;
        for (LocalDate d = cal.today(); !d.isAfter(cal.lastBookable()); d = d.plusDays(1)) {
            if (cal.dayState(d, m.getCode(), t.lead(), t.days(), t.zoneName()).available() && !full.contains(d)) {
                firstBookable = d;
                break;
            }
        }
        return new CalendarResponse(ym.toString(), ref(t.zone()), firstBookable, cal.lastBookable(),
                YearMonth.from(cal.today()).toString(), YearMonth.from(cal.lastBookable()).toString(), days,
                sorted(t.days()), t.lead(), cal.orderCutoffHour());
    }

    /** delivery.slots: each slot of the method on a day, "full" when the day can't be booked or the slot is taken. */
    public List<SlotView> slots(String postcode, String methodCode, String date, String storeCode) {
        DeliveryMethod m = enabled(methodCode == null || methodCode.isBlank() ? DeliveryMethod.SCHEDULED : methodCode);
        Target t = target(m, postcode, storeCode);
        LocalDate day;
        try {
            day = LocalDate.parse(date == null ? "" : date.trim());
        } catch (DateTimeParseException e) {
            throw ApiException.validation("date", "Choose a date");
        }
        if (!m.isSlotted()) return List.of();
        DeliveryCalendar cal = lookup.calendar();
        boolean dayOpen = cal.dayState(day, m.getCode(), t.lead(), t.days(), t.zoneName()).available();
        List<TimeSlot> slots = lookup.activeSlots(m);
        Map<Long, Integer> left = t.zone() == null ? Map.of() : lookup.remaining(t.zone().getId(), day, slots);
        List<SlotView> out = new ArrayList<>();
        for (TimeSlot s : slots) {
            int remaining = left.getOrDefault(s.getId(), s.getDefaultCapacity());
            boolean started = day.equals(cal.today()) && !s.getStartsAt().isAfter(cal.now().toLocalTime());
            out.add(new SlotView(s.getLabel(), dayOpen && !started && remaining > 0 ? "available" : "full"));
        }
        return out;
    }

    /** delivery.pickupStores: open stores (none while Self Pickup is off), pick-up times and the next 7 days. */
    public PickupStoresResponse pickupStores() {
        Optional<DeliveryMethod> pickup = methods.findAllByOrderBySortOrderAsc().stream()
                .filter(m -> m.isCollect() && m.isEnabled()).findFirst();
        List<PickupStore> open = pickup.isPresent() ? stores.findByActiveTrueOrderByNameAsc() : List.of();
        List<String> slots = methods.findByCode(DeliveryMethod.PICKUP)
                .map(m -> lookup.activeSlots(m).stream().map(TimeSlot::getLabel).toList()).orElse(List.of());
        List<LocalDate> dates = lookup.calendar().pickupDates(props.pickupDatesOrDefault());
        return new PickupStoresResponse(open.stream().map(mapper::toStoreView).toList(), slots, dates);
    }

    private DeliveryMethod enabled(String code) {
        DeliveryMethod m = lookup.method(code);
        if (!m.isEnabled()) throw ApiException.businessRule("METHOD_UNAVAILABLE", m.getName() + " is not available right now.");
        return m;
    }
    // ---------------------------------------------------------------- internal fee

    /** POST /internal/delivery/fee: never throws for business outcomes; they come back as available=false + reason. */
    public FeeResponse fee(FeeRequest req) {
        FeeResponse r = feeOf(req);
        return r.zoneId() == null ? r : r.withZoneName(zones.findById(r.zoneId()).map(DeliveryZone::getName).orElse(null));
    }

    private FeeResponse feeOf(FeeRequest req) {
        DeliveryMethod m = lookup.method(req.method());
        DeliveryCalendar cal = lookup.calendar();
        if (!m.isEnabled()) return new FeeResponse(null, null, false, false, null, "METHOD_UNAVAILABLE");

        if (m.isCollect()) {
            Optional<PickupStore> store = req.pickupStoreCode() == null || req.pickupStoreCode().isBlank()
                    ? stores.findByActiveTrueOrderByNameAsc().stream().findFirst()
                    : stores.findByCode(req.pickupStoreCode()).filter(PickupStore::isActive);
            if (store.isEmpty()) return new FeeResponse(BigDecimal.ZERO.setScale(2), null, false, false, null, "PICKUP_STORE_UNKNOWN");
            DeliveryZone zone = lookup.zoneOf(store.get()).orElse(null);
            return withDateAndSlot(m, cal, zone, null, BigDecimal.ZERO.setScale(2), null, req);
        }

        String postcode = req.postcode();
        if ((postcode == null || postcode.isBlank()) && req.customerId() != null) {
            postcode = locations.savedPostcode(req.customerId()).orElse(null);
        }
        if (postcode == null || postcode.isBlank()) {
            BigDecimal fee = FeeRules.fee(m, false, null, null, req.subtotal());
            return new FeeResponse(fee, FeeRules.freeOver(m, false, null), true, req.slotCode() == null, null, null);
        }
        List<ZoneDeliveryOption> rows = options.findByPostcode(DeliveryLookup.postcode(postcode));
        if (rows.isEmpty()) return new FeeResponse(m.getBaseFee(), null, false, false, null, "OUT_OF_AREA");
        Optional<ZoneDeliveryOption> o = rows.stream().filter(r -> r.getMethodCode().equalsIgnoreCase(m.getCode())).findFirst();
        Long zoneId = rows.getFirst().getZoneId();
        if (o.isEmpty()) return new FeeResponse(null, null, false, false, zoneId, "METHOD_UNAVAILABLE");
        BigDecimal fee = FeeRules.fee(m, true, o.get().getFee(), o.get().getFreeDeliveryThreshold(), req.subtotal());
        BigDecimal freeOver = FeeRules.freeOver(m, true, o.get().getFreeDeliveryThreshold());
        DeliveryZone zone = lookup.zoneFor(postcode).orElse(null);
        return withDateAndSlot(m, cal, zone, lookup.days(zoneId), fee, freeOver, req);
    }

    private FeeResponse withDateAndSlot(DeliveryMethod m, DeliveryCalendar cal, DeliveryZone zone, Set<Integer> days,
                                        BigDecimal fee, BigDecimal freeOver, FeeRequest req) {
        Long zoneId = zone == null ? null : zone.getId();
        int lead = zone == null || zone.getLeadDays() == null ? 0 : zone.getLeadDays();
        String zoneName = zone == null ? null : zone.getName();
        LocalDate date = req.date();
        if (date == null && DeliveryMethod.EXPRESS.equals(m.getCode())) date = cal.today();
        if (date != null && !cal.dayState(date, m.getCode(), lead, days, zoneName).available()) {
            String reason = DeliveryMethod.EXPRESS.equals(m.getCode()) ? "EXPRESS_CUTOFF" : "DATE_UNAVAILABLE";
            return new FeeResponse(fee, freeOver, false, false, zoneId, reason);
        }
        if (!m.isSlotted() || req.slotCode() == null || req.slotCode().isBlank()) {
            return new FeeResponse(fee, freeOver, true, !m.isSlotted(), zoneId, null);
        }
        Optional<TimeSlot> slot = lookup.slot(m, req.slotCode()).filter(TimeSlot::isActive);
        if (slot.isEmpty()) return new FeeResponse(fee, freeOver, true, false, zoneId, "SLOT_UNKNOWN");
        if (date == null || zoneId == null) return new FeeResponse(fee, freeOver, true, true, zoneId, null);
        int left = lookup.remaining(zoneId, date, List.of(slot.get())).getOrDefault(slot.get().getId(), 0);
        return left > 0
                ? new FeeResponse(fee, freeOver, true, true, zoneId, null)
                : new FeeResponse(fee, freeOver, true, false, zoneId, "SLOT_FULL");
    }
}