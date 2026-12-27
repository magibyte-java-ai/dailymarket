package com.dailymarket.delivery.service;

import com.dailymarket.delivery.domain.BlackoutDate;
import com.dailymarket.delivery.domain.BlackoutType;
import com.dailymarket.delivery.domain.DeliveryMethod;
import com.dailymarket.delivery.domain.DeliverySettings;
import com.dailymarket.delivery.domain.DeliveryZone;
import com.dailymarket.delivery.domain.HandlingOption;
import com.dailymarket.delivery.domain.PickupStore;
import com.dailymarket.delivery.domain.TimeSlot;
import com.dailymarket.delivery.domain.ZoneDay;
import com.dailymarket.delivery.domain.ZoneMethodFee;
import com.dailymarket.delivery.dto.DeliverySettingsDto;
import com.dailymarket.delivery.dto.DeliverySettingsDto.HandlingDto;
import com.dailymarket.delivery.dto.DeliverySettingsDto.MethodDto;
import com.dailymarket.delivery.dto.DeliverySettingsDto.SpecialDto;
import com.dailymarket.delivery.dto.DeliverySettingsDto.StoreDto;
import com.dailymarket.delivery.dto.DeliverySettingsDto.ZoneDto;
import com.dailymarket.delivery.mapper.DeliveryMapper;
import com.dailymarket.delivery.repository.BlackoutDateRepository;
import com.dailymarket.delivery.repository.DeliveryMethodRepository;
import com.dailymarket.delivery.repository.DeliverySettingsRepository;
import com.dailymarket.delivery.repository.DeliveryZoneRepository;
import com.dailymarket.delivery.repository.HandlingOptionRepository;
import com.dailymarket.delivery.repository.PickupStoreRepository;
import com.dailymarket.delivery.repository.PostcodeRangeRepository;
import com.dailymarket.delivery.repository.SlotCapacityRepository;
import com.dailymarket.delivery.repository.TimeSlotRepository;
import com.dailymarket.delivery.repository.ZoneDayRepository;
import com.dailymarket.delivery.repository.ZoneMethodFeeRepository;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.persistence.audit.AdminAudit;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** admin.delivery.get / save: methods, zones (ranges, fees, days), config, slots, blackout dates, handling, pickup. */
@Service
public class DeliverySettingsService {

    private final DeliverySettingsRepository settingsRepo;
    private final DeliveryMethodRepository methods;
    private final DeliveryZoneRepository zones;
    private final ZoneDayRepository zoneDays;
    private final ZoneMethodFeeRepository fees;
    private final PostcodeRangeRepository ranges;
    private final TimeSlotRepository slots;
    private final BlackoutDateRepository blackouts;
    private final HandlingOptionRepository handling;
    private final PickupStoreRepository stores;
    private final DeliveryLookup lookup;
    private final DeliveryMapper mapper;
    private final AdminAudit audit;
    private final SlotCapacityRepository capacities;

    public DeliverySettingsService(DeliverySettingsRepository settingsRepo, DeliveryMethodRepository methods,
                                   DeliveryZoneRepository zones, ZoneDayRepository zoneDays, ZoneMethodFeeRepository fees,
                                   PostcodeRangeRepository ranges, TimeSlotRepository slots, BlackoutDateRepository blackouts,
                                   HandlingOptionRepository handling, PickupStoreRepository stores, DeliveryLookup lookup,
                                   DeliveryMapper mapper, AdminAudit audit,
                                   SlotCapacityRepository capacities) {
        this.settingsRepo = settingsRepo;
        this.methods = methods;
        this.zones = zones;
        this.zoneDays = zoneDays;
        this.fees = fees;
        this.ranges = ranges;
        this.slots = slots;
        this.blackouts = blackouts;
        this.handling = handling;
        this.stores = stores;
        this.lookup = lookup;
        this.mapper = mapper;
        this.audit = audit;
        this.capacities = capacities;
    }

    @Transactional(readOnly = true)
    public DeliverySettingsDto get() {
        List<DeliveryMethod> all = methods.findAllByOrderBySortOrderAsc();
        Map<Long, String> codeById = all.stream().collect(Collectors.toMap(DeliveryMethod::getId, DeliveryMethod::getCode));
        Map<String, DeliveryMethod> byCode = all.stream().collect(Collectors.toMap(m -> m.getCode().toLowerCase(Locale.ROOT), Function.identity()));
        List<DeliveryMethod> delivering = all.stream().filter(m -> !m.isCollect()).toList();

        Map<Long, List<List<Integer>>> rangesByZone = new TreeMap<>();
        for (PostcodeRangeRepository.Range r : ranges.findAll()) {
            rangesByZone.computeIfAbsent(r.zoneId(), k -> new ArrayList<>()).add(List.of(r.from(), r.to()));
        }
        Map<Long, List<Integer>> daysByZone = new TreeMap<>();
        for (ZoneDay d : lookup.allDays()) daysByZone.computeIfAbsent(d.getZoneId(), k -> new ArrayList<>()).add((int) d.getWeekday());
        Map<Long, Map<String, BigDecimal>> feesByZone = new TreeMap<>();
        for (ZoneMethodFee f : fees.findAll()) {
            feesByZone.computeIfAbsent(f.getZoneId(), k -> new LinkedHashMap<>()).put(codeById.get(f.getDeliveryMethodId()), f.getFee());
        }
        List<ZoneDto> zoneDtos = zones.findAllByOrderByCodeAsc().stream().filter(DeliveryZone::isActive).map(z -> {
            Map<String, BigDecimal> zf = feesByZone.getOrDefault(z.getId(), Map.of());
            Map<String, BigDecimal> shown = new LinkedHashMap<>();
            for (DeliveryMethod m : delivering) shown.put(m.getCode(), zf.get(m.getCode()));   // null = not offered
            return new ZoneDto(z.getCode(), z.getName(), z.getAreas() == null ? "" : z.getAreas(),
                    rangesByZone.getOrDefault(z.getId(), List.of()), daysByZone.getOrDefault(z.getId(), List.of()).stream().sorted().toList(),
                    shown, z.getFreeDeliveryThreshold(), (int) z.getLeadDays());
        }).toList();

        DeliverySettings s = lookup.settings();
        Map<String, String> holidays = new LinkedHashMap<>();
        Map<String, String> closures = new LinkedHashMap<>();
        for (BlackoutDate b : blackouts.findAllByOrderByBlackoutDateAsc()) {
            (b.getBlackoutType() == BlackoutType.HOLIDAY ? holidays : closures).put(b.getBlackoutDate().toString(), b.getReason());
        }
        SpecialDto special = new SpecialDto((int) s.getSpecialDaysAhead(), labels(byCode.get(DeliveryMethod.SPECIAL)),
                handling.findAllByOrderBySortOrderAsc().stream().filter(HandlingOption::isActive)
                        .map(h -> new HandlingDto(h.getCode(), h.getName())).toList());
        int capacity = all.stream().filter(DeliveryMethod::isSlotted)
                .flatMap(m -> slots.findByDeliveryMethodIdAndActiveTrueOrderBySortOrderAsc(m.getId()).stream())
                .mapToInt(TimeSlot::getDefaultCapacity).max().orElse(DEFAULT_SLOT_CAPACITY);
        return new DeliverySettingsDto(
                all.stream().map(m -> new MethodDto(m.getCode(), m.getMethodGroup(), QuoteService.icon(m.getCode()), m.getName(),
                        m.getDescription(), m.getBaseFee(), m.getFreeDeliveryThreshold(), m.isEnabled())).toList(),
                zoneDtos, (int) s.getBookingWindowDays(), (int) s.getOrderCutoffHour(), (int) s.getExpressCutoffHour(),
                holidays, closures, labels(byCode.get(DeliveryMethod.SCHEDULED)), special,
                stores.findByActiveTrueOrderByNameAsc().stream().map(mapper::toStoreDto).toList(),
                labels(byCode.get(DeliveryMethod.PICKUP)), capacity);
    }

    static final int DEFAULT_SLOT_CAPACITY = 20;

    private List<String> labels(DeliveryMethod m) {
        return m == null ? List.of() : slots.findByDeliveryMethodIdAndActiveTrueOrderBySortOrderAsc(m.getId()).stream().map(TimeSlot::getLabel).toList();
    }

    /** admin.delivery.save: the whole settings object (each page section sends it with its own part changed). */
    @Transactional
    public DeliverySettingsDto save(DeliverySettingsDto dto) {
        Map<String, DeliveryMethod> byCode = methods.findAllByOrderBySortOrderAsc().stream()
                .collect(Collectors.toMap(m -> m.getCode().toLowerCase(Locale.ROOT), Function.identity()));
        Map<String, String> errors = DeliverySettingsRules.validate(dto, id -> {
            DeliveryMethod m = byCode.get(id.toLowerCase(Locale.ROOT));
            return m == null ? null : m.getMethodGroup();
        });
        if (!errors.isEmpty()) throw ApiException.validation(errors);

        for (MethodDto m : dto.shipping()) {
            DeliveryMethod e = byCode.get(m.id().toLowerCase(Locale.ROOT));
            e.setName(m.label().trim());
            if (m.detail() != null) e.setDescription(m.detail().isBlank() ? null : m.detail().trim());
            e.setBaseFee(m.fee().setScale(2, RoundingMode.HALF_UP));
            e.setFreeDeliveryThreshold(m.freeOver());
            e.setEnabled(!Boolean.FALSE.equals(m.enabled()));
        }

        DeliverySettings s = settingsRepo.findById(DeliverySettings.ID).orElseGet(lookup::settings);
        s.setBookingWindowDays(dto.windowDays().shortValue());
        s.setOrderCutoffHour(dto.orderCutoffHour().shortValue());
        s.setExpressCutoffHour(dto.expressCutoffHour().shortValue());
        s.setSpecialDaysAhead(dto.special().daysAhead().shortValue());
        settingsRepo.save(s);

        saveZones(dto.zones(), byCode);
        saveBlackouts(dto.holidays(), dto.closures());
        syncSlots(byCode.get(DeliveryMethod.SCHEDULED), nonNull(dto.scheduledWindows()), "scheduledWindows");
        syncSlots(byCode.get(DeliveryMethod.SPECIAL), nonNull(dto.special().slots()), "special.slots");
        syncSlots(byCode.get(DeliveryMethod.PICKUP), nonNull(dto.pickupSlots()), "pickupSlots");
        saveHandling(dto.special().handling() == null ? List.of() : dto.special().handling());
        saveStores(dto.pickupStores() == null ? List.of() : dto.pickupStores());
        slots.setDefaultCapacity(dto.slotCapacity());
        capacities.resizeFrom(lookup.calendar().today(), dto.slotCapacity());

        long on = dto.shipping().stream().filter(m -> !Boolean.FALSE.equals(m.enabled())).count();
        audit.record("delivery.settings.update", "delivery-settings", "1", "Delivery settings saved",
                Map.of("zones", dto.zones().size(), "optionsOn", on));
        return get();
    }

    private static <T> List<T> nonNull(List<T> list) {
        return list == null ? List.of() : list;
    }

    private void saveZones(List<ZoneDto> list, Map<String, DeliveryMethod> byCode) {
        Map<String, DeliveryZone> existing = zones.findAllByOrderByCodeAsc().stream()
                .collect(Collectors.toMap(z -> z.getCode().toLowerCase(Locale.ROOT), Function.identity()));
        // free every zone's ranges first, so ranges can move between zones without tripping the exclusion constraint
        existing.values().forEach(z -> ranges.deleteByZone(z.getId()));
        DeliveryMethod pickup = byCode.get(DeliveryMethod.PICKUP);
        for (ZoneDto z : list) {
            DeliveryZone e = existing.getOrDefault(z.id().trim().toLowerCase(Locale.ROOT), new DeliveryZone());
            if (e.getId() == null) e.setCode(z.id().trim());
            e.setName(z.name().trim());
            e.setAreas(z.areas() == null || z.areas().isBlank() ? null : z.areas().trim());
            e.setFreeDeliveryThreshold(z.freeOver());
            e.setLeadDays(z.leadDays().shortValue());
            e.setActive(true);
            DeliveryZone saved = zones.saveAndFlush(e);
            for (List<Integer> r : z.ranges()) ranges.insert(saved.getId(), r.get(0), r.get(1));
            zoneDays.deleteByZoneId(saved.getId());
            z.days().stream().distinct().forEach(d -> zoneDays.save(new ZoneDay(saved.getId(), d.shortValue())));
            fees.deleteByZoneId(saved.getId());
            if (z.fees() != null) {
                z.fees().forEach((code, fee) -> {
                    DeliveryMethod m = byCode.get(code.toLowerCase(Locale.ROOT));
                    if (fee != null && !m.isCollect()) fees.save(new ZoneMethodFee(saved.getId(), m.getId(), fee.setScale(2, RoundingMode.HALF_UP)));
                });
            }
            if (pickup != null) fees.save(new ZoneMethodFee(saved.getId(), pickup.getId(), BigDecimal.ZERO.setScale(2)));
        }
        Set<String> listed = list.stream().map(z -> z.id().trim().toLowerCase(Locale.ROOT)).collect(Collectors.toSet());
        existing.forEach((code, z) -> {
            if (listed.contains(code)) return;                         // zones are deactivated, never deleted (shipments refer to them)
            z.setActive(false);
            zones.save(z);                                             // detached by the fee rewrite above: merge
        });
    }

    private void saveBlackouts(Map<String, String> holidays, Map<String, String> closures) {
        Map<LocalDate, BlackoutDate> wanted = new LinkedHashMap<>();
        if (holidays != null) holidays.forEach((d, r) -> wanted.put(LocalDate.parse(d), new BlackoutDate(LocalDate.parse(d), BlackoutType.HOLIDAY, r.trim())));
        if (closures != null) closures.forEach((d, r) -> wanted.put(LocalDate.parse(d), new BlackoutDate(LocalDate.parse(d), BlackoutType.CLOSURE, r.trim())));
        Map<LocalDate, BlackoutDate> current = blackouts.findAllByOrderByBlackoutDateAsc().stream()
                .collect(Collectors.toMap(BlackoutDate::getBlackoutDate, Function.identity()));
        current.forEach((date, b) -> {
            if (!wanted.containsKey(date)) blackouts.delete(b);
        });
        blackouts.flush();
        wanted.forEach((date, w) -> {
            BlackoutDate b = current.get(date);
            if (b == null) {
                blackouts.save(w);
            } else {
                b.setBlackoutType(w.getBlackoutType());
                b.setReason(w.getReason());
            }
        });
    }

    /** Keeps slot ids (capacity rows refer to them): listed labels are (re)activated in order, others deactivated. */
    private void syncSlots(DeliveryMethod method, List<String> labels, String field) {
        if (method == null) return;
        Map<String, TimeSlot> current = slots.findByDeliveryMethodIdOrderBySortOrderAsc(method.getId()).stream()
                .collect(Collectors.toMap(TimeSlot::getLabel, Function.identity()));
        List<String> wanted = labels.stream().filter(l -> l != null && !l.isBlank()).map(String::trim).distinct().toList();
        for (int i = 0; i < wanted.size(); i++) {
            String label = wanted.get(i);
            TimeSlot t = current.get(label);
            if (t == null) {
                SlotLabels.Times times = SlotLabels.parse(label)
                        .orElseThrow(() -> ApiException.validation(field, "Write new slots with their times, e.g. \"Evening (6 pm \u2013 8 pm)\""));
                t = new TimeSlot();
                t.setDeliveryMethodId(method.getId());
                t.setLabel(label);
                t.setStartsAt(times.start());
                t.setEndsAt(times.end());
                t.setDefaultCapacity(DEFAULT_SLOT_CAPACITY);
            }
            t.setSortOrder(i + 1);
            t.setActive(true);
            slots.save(t);
        }
        current.values().stream().filter(t -> !wanted.contains(t.getLabel())).forEach(t -> t.setActive(false));
    }

    private void saveHandling(List<HandlingDto> list) {
        Map<String, HandlingOption> current = handling.findAllByOrderBySortOrderAsc().stream()
                .collect(Collectors.toMap(h -> h.getCode().toLowerCase(Locale.ROOT), Function.identity()));
        Set<String> listed = new HashSet<>();
        for (int i = 0; i < list.size(); i++) {
            HandlingDto h = list.get(i);
            String code = h.id() == null || h.id().isBlank() ? slug(h.label()) : h.id().trim();
            HandlingOption e = current.getOrDefault(code.toLowerCase(Locale.ROOT), new HandlingOption());
            if (e.getId() == null) {
                e.setCode(code);
                e.setFee(BigDecimal.ZERO.setScale(2));
            }
            e.setName(h.label().trim());
            e.setSortOrder(i + 1);
            e.setActive(true);
            handling.save(e);
            listed.add(code.toLowerCase(Locale.ROOT));
        }
        current.forEach((code, h) -> {
            if (!listed.contains(code)) h.setActive(false);
        });
    }

    /**
     * Pickup stores: listed stores are created or edited; stores left out are switched off (orders refer to them).
     * A store added here has no inventory store yet (inventory_store_id is linked when inventory creates it).
     */
    private void saveStores(List<StoreDto> list) {
        Map<String, PickupStore> current = stores.findAllByOrderByNameAsc().stream()
                .collect(Collectors.toMap(p -> p.getCode().toLowerCase(Locale.ROOT), Function.identity()));
        Set<String> listed = new HashSet<>();
        for (StoreDto dto : list) {
            String code = dto.id() == null || dto.id().isBlank() ? slug(dto.name()) : dto.id().trim();
            PickupStore s = current.get(code.toLowerCase(Locale.ROOT));
            if (s == null) {
                s = new PickupStore();
                s.setCode(code);
            }
            s.setName(dto.name().trim());
            s.setAddress(dto.address().trim());
            s.setOpeningHours(dto.hours() == null || dto.hours().isBlank() ? DEFAULT_HOURS : dto.hours().trim());
            s.setActive(true);
            stores.save(s);
            listed.add(code.toLowerCase(Locale.ROOT));
        }
        current.forEach((code, s) -> {
            if (!listed.contains(code)) s.setActive(false);
        });
    }

    static final String DEFAULT_HOURS = "Mon \u2013 Sun, 10am \u2013 8pm";

    static String slug(String text) {
        String s = text == null ? "" : text.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
        return s.isEmpty() ? "item" : s;
    }
}