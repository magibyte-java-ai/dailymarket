package com.dailymarket.delivery.service;

import com.dailymarket.delivery.client.OrderClient;
import com.dailymarket.delivery.config.DeliveryProperties;
import com.dailymarket.delivery.domain.Driver;
import com.dailymarket.delivery.domain.Shipment;
import com.dailymarket.delivery.domain.ShipmentStatus;
import com.dailymarket.delivery.domain.TrackingEvent;
import com.dailymarket.delivery.dto.TrackingInfo;
import com.dailymarket.delivery.mapper.DeliveryMapper;
import com.dailymarket.delivery.repository.DeliveryMethodRepository;
import com.dailymarket.delivery.repository.DriverRepository;
import com.dailymarket.delivery.repository.PickupStoreRepository;
import com.dailymarket.delivery.domain.PickupStore;
import com.dailymarket.delivery.domain.DeliveryMethod;
import com.dailymarket.delivery.dto.PickupStoresResponse;
import java.math.BigDecimal;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import com.dailymarket.delivery.repository.ShipmentRepository;
import com.dailymarket.delivery.repository.TrackingEventRepository;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.security.CurrentUser;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * orders.track. The order (owner, contact, status) comes from dm-order-app-service; the shipment, driver and timeline are
 * ours. Owners see their order; guests must send ?contact= (e-mail or phone); other customers get 404.
 * Staff can track any order, and still get the shipment view when dm-order-app-service is down.
 */
@Service
@Transactional(readOnly = true)
public class TrackingService {

    private static final Logger log = LoggerFactory.getLogger(TrackingService.class);
    private static final List<String> STEPS = List.of("ordered", "confirmed", "packed", "in_transit", "delivered");
    private static final Set<String> CANCELABLE = Set.of("ordered", "confirmed");
    /** prototype fmtLong: toLocaleDateString("en-MY", { weekday: "long", day: "numeric", month: "short" }) = "Tuesday, 22 Dec". */
    static final DateTimeFormatter LONG_DAY = DateTimeFormatter.ofPattern("EEEE, d MMM", Locale.ENGLISH);
    /** prototype fmtWhen: "Tue 25 Nov, 9:05 am". */
    static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("EEE d MMM, h:mm a", Locale.ENGLISH);
    private static final String DOT = " \u00b7 ";

    private final OrderClient orders;
    private final ShipmentRepository shipments;
    private final TrackingEventRepository events;
    private final DriverRepository drivers;
    private final DeliveryLookup lookup;
    private final DeliveryMapper mapper;
    private final DeliveryProperties props;
    private final Clock clock;
    private final PickupStoreRepository stores;
    private final DeliveryMethodRepository methods;

    public TrackingService(OrderClient orders, ShipmentRepository shipments, TrackingEventRepository events,
                           DriverRepository drivers, DeliveryLookup lookup, DeliveryMapper mapper,
                           DeliveryProperties props, Clock clock,
                           PickupStoreRepository stores, DeliveryMethodRepository methods) {
        this.orders = orders;
        this.shipments = shipments;
        this.events = events;
        this.drivers = drivers;
        this.lookup = lookup;
        this.mapper = mapper;
        this.props = props;
        this.clock = clock;
        this.stores = stores;
        this.methods = methods;
    }

    public TrackingInfo track(String orderNumber, String contact, CurrentUser user) {
        String notFound = "We couldn't find order " + orderNumber + ". Check the number in your confirmation e-mail.";
        OrderClient.OrderView order;
        if (user.isAdmin()) {
            order = adminOrder(orderNumber);
        } else {
            order = orders.find(orderNumber).orElseThrow(() -> new ApiException(
                    com.dailymarket.platform.error.ErrorCode.NOT_FOUND, "NOT_FOUND", notFound));
            checkAccess(order, contact, user, notFound);
        }
        Optional<Shipment> shipment = shipments.findByOrderNumber(orderNumber);
        if (order == null && shipment.isEmpty()) {
            throw new ApiException(com.dailymarket.platform.error.ErrorCode.NOT_FOUND, "NOT_FOUND", notFound);
        }
        return build(orderNumber, order, shipment.orElse(null));
    }

    private OrderClient.OrderView adminOrder(String orderNumber) {
        try {
            return orders.find(orderNumber).orElse(null);
        } catch (RuntimeException e) {          // read-path fallback for staff: the shipment view is still useful
            log.warn("dm-order-app-service unavailable for tracking {}: {}", orderNumber, e.getMessage());
            return null;
        }
    }

    static void checkAccess(OrderClient.OrderView order, String contact, CurrentUser user, String notFound) {
        if (user.isAuthenticated() && Objects.equals(user.userId(), order.customerId())) return;
        if (contact != null && !contact.isBlank()) {
            if (contactMatches(order.contact(), contact)) return;
            throw new ApiException(com.dailymarket.platform.error.ErrorCode.FORBIDDEN, "CONTACT_MISMATCH","The e-mail or mobile number doesn't match this order.");
        }
        if (user.isAuthenticated()) {
            throw new ApiException(com.dailymarket.platform.error.ErrorCode.NOT_FOUND, "NOT_FOUND", notFound);
        }
        throw new ApiException(com.dailymarket.platform.error.ErrorCode.VALIDATION_FAILED, "CONTACT_REQUIRED",
                "Enter the e-mail or mobile number you used at checkout.", Map.of("contact", "Enter your e-mail or mobile number."));
    }

    static boolean contactMatches(OrderClient.Contact c, String given) {
        if (c == null) return false;
        String g = given.trim();
        if (g.contains("@")) return c.email() != null && c.email().trim().equalsIgnoreCase(g);
        String digits = g.replaceAll("\\D", "");
        String phone = c.phone() == null ? "" : c.phone().replaceAll("\\D", "");
        if (digits.length() < 7 || phone.length() < 7) return false;
        // 0102486720 and +60102486720 are the same number: compare without country/trunk prefix
        return strip(digits).equals(strip(phone));
    }

    private static String strip(String digits) {
        String d = digits.startsWith("60") ? digits.substring(2) : digits;
        return d.startsWith("0") ? d.substring(1) : d;
    }

    private TrackingInfo build(String orderNumber, OrderClient.OrderView order, Shipment s) {
        ZoneId tz = lookup.timezone();
        LocalDate today = LocalDate.now(clock.withZone(tz));
        List<TrackingEvent> timeline = s == null ? List.of() : events.findByShipmentIdOrderByCreatedAtDesc(s.getId());
        OrderClient.Fulfilment f = order == null ? null : order.fulfilment();
        boolean pickup = s != null ? s.isPickup() : f != null && "pickup".equalsIgnoreCase(f.type());
        String status = order != null && order.status() != null ? order.status() : derived(s, timeline);
        boolean canceled = "canceled".equals(status);
        List<OrderClient.HistoryEntry> history = order == null || order.history() == null ? List.of() : order.history();

        int reached = canceled
                ? history.stream().mapToInt(h -> STEPS.indexOf(h.status())).max().orElse(0)
                : STEPS.indexOf(status);
        List<TrackingInfo.Step> steps = new ArrayList<>();
        for (int i = 0; i < STEPS.size(); i++) {
            String id = STEPS.get(i);
            OffsetDateTime at = lastAt(history, id);
            if (at == null) at = stepTime(id, order, s, timeline);
            steps.add(new TrackingInfo.Step(id, label(id, pickup), !canceled && i <= reached, !canceled && i == reached, at));
        }

        Driver d = s == null || s.getDriverId() == null ? null : drivers.findById(s.getDriverId()).orElse(null);
        TrackingInfo.DriverView driver = d == null ? null : mapper.toDriverView(d);
        TrackingInfo.Tracking tracking = s == null ? null : new TrackingInfo.Tracking(s.getTrackingNumber(), s.getCarrier(), driver,
                s.getStatus() == ShipmentStatus.READY_FOR_PICKUP ? s.getCollectionCode() : null);
        PickupStore store = pickup ? store(order, s) : null;
        String slot = slotLabel(f);

        List<TrackingInfo.Event> evts = new ArrayList<>();
        if (!history.isEmpty()) {
            for (OrderClient.HistoryEntry h : history) {
                String[] tt = describe(orderNumber, order, h, pickup, store, tracking);
                if (tt != null) evts.add(new TrackingInfo.Event(h.status(), tt[0], tt[1], h.at()));
            }
        } else {
            timeline.forEach(e -> evts.add(new TrackingInfo.Event(e.getStatus(), e.getTitle(), e.getDescription(), e.getCreatedAt())));
        }
        if (order != null && order.refunds() != null) {
            for (OrderClient.Refund r : order.refunds()) {
                evts.add(new TrackingInfo.Event("refund", "Refund started", "RM" + money(r.amount()) + " back to your "
                        + ("wallet".equals(r.to()) ? "DailyMarket wallet" : "original payment method") + " in 3\u20137 working days.", r.at()));
            }
        }
        evts.sort(Comparator.comparing(TrackingInfo.Event::at, Comparator.nullsLast(Comparator.reverseOrder())));

        DeliveryProperties.Help help = props.helpOrDefault();
        return TrackingInfo.builder()
                .orderId(order != null && order.orderNumber() != null ? order.orderNumber() : orderNumber)
                .status(status)
                .statusLabel(statusLabel(status, pickup))
                .fulfilmentType(pickup ? "pickup" : "delivery")
                .estimate(estimate(order, s, f, status, pickup, store, slot, today, tz))
                .steps(steps)
                .tracking(tracking)
                .live(null)
                .events(evts)
                .canCancel(CANCELABLE.contains(status))
                .help(new TrackingInfo.Help(help.whatsapp(), help.phone()))
                .payment(order == null ? null : new TrackingInfo.Payment(order.paymentStatus(), order.paymentMethod()))
                .total(order == null ? null : order.total())
                .itemCount(order == null || order.items() == null ? null
                        : order.items().stream().mapToInt(i -> i.quantity() == null ? 0 : i.quantity()).sum())
                .details(details(order, f, pickup, store, slot))
                .build();
    }

    /** Order status from the shipment alone (when dm-order-app-service didn't answer). */
    static String derived(Shipment s, List<TrackingEvent> timeline) {
        if (s == null) return "ordered";
        if (timeline.stream().anyMatch(e -> "canceled".equals(e.getStatus()))) return "canceled";
        return switch (s.getStatus()) {
            case CREATED -> "confirmed";
            case PACKED -> "packed";
            case OUT_FOR_DELIVERY, READY_FOR_PICKUP, FAILED -> "in_transit";
            case DELIVERED -> "delivered";
        };
    }

    static String label(String step, boolean pickup) {
        return switch (step) {
            case "ordered" -> "Order placed";
            case "confirmed" -> "Confirmed";
            case "packed" -> "Packed";
            case "in_transit" -> pickup ? "Ready for pickup" : "Out for delivery";
            default -> pickup ? "Collected" : "Delivered";
        };
    }

    static String statusLabel(String status, boolean pickup) {
        return "canceled".equals(status) ? "Canceled" : STEPS.contains(status) ? label(status, pickup) : status;
    }

    private static OffsetDateTime lastAt(List<OrderClient.HistoryEntry> history, String status) {
        OffsetDateTime at = null;
        for (OrderClient.HistoryEntry h : history) if (status.equals(h.status())) at = h.at();
        return at;
    }

    private static OffsetDateTime stepTime(String step, OrderClient.OrderView order, Shipment s, List<TrackingEvent> timeline) {
        return switch (step) {
            case "ordered" -> order != null ? order.createdAt() : s == null ? null : s.getCreatedAt();
            case "packed" -> first(timeline, "packed");
            case "in_transit" -> Optional.ofNullable(first(timeline, "out_for_delivery")).orElse(first(timeline, "ready_for_pickup"));
            case "delivered" -> s != null && s.getDeliveredAt() != null ? s.getDeliveredAt() : order == null ? null : order.deliveredAt();
            default -> null;
        };
    }

    private static OffsetDateTime first(List<TrackingEvent> timeline, String status) {
        return timeline.stream().filter(e -> status.equals(e.getStatus()))
                .map(TrackingEvent::getCreatedAt).min(Comparator.naturalOrder()).orElse(null);
    }

    private PickupStore store(OrderClient.OrderView order, Shipment s) {
        if (s != null && s.getPickupStoreId() != null) {
            Optional<PickupStore> st = stores.findById(s.getPickupStoreId());
            if (st.isPresent()) return st.get();
        }
        if (order != null && order.pickupStoreCode() != null) {
            Optional<PickupStore> st = stores.findByCode(order.pickupStoreCode());
            if (st.isPresent()) return st.get();
        }
        return stores.findByActiveTrueOrderByNameAsc().stream().findFirst().orElse(null);
    }

    /** The order's slot as the shopper chose it (slot codes are labels; numeric ids are resolved). */
    private String slotLabel(OrderClient.Fulfilment f) {
        if (f == null || f.slotCode() == null || f.slotCode().isBlank()) return null;
        if (f.method() == null) return f.slotCode();
        return methods.findByCode(f.method()).flatMap(m -> lookup.slot(m, f.slotCode())).map(t -> t.getLabel()).orElse(f.slotCode());
    }

    /** Event title and text for an order status change (prototype tracking.js describe()). */
    static String[] describe(String orderNumber, OrderClient.OrderView o, OrderClient.HistoryEntry h, boolean pickup,
                             PickupStore store, TrackingInfo.Tracking tr) {
        String storeName = store == null ? null : store.getName();
        String pay = o.paymentStatus() == null ? "" : o.paymentStatus();
        String note = h.note() == null || h.note().isBlank() ? null : h.note();
        return switch (h.status() == null ? "" : h.status()) {
            case "ordered" -> new String[]{"Order placed", "We received order " + orderNumber
                    + (Set.of("unpaid", "pending", "failed").contains(pay) ? " \u2014 waiting for payment"
                    : "cod_due".equals(pay) ? " \u2014 pay on delivery" : " and your payment") + "."};
            case "confirmed" -> new String[]{"Order confirmed", "The store accepted your order and is preparing it."};
            case "packed" -> new String[]{"Packed", "Your items were cut, cleaned and packed at " + (storeName == null ? "DailyMart" : storeName) + "."};
            case "in_transit" -> pickup
                    ? new String[]{"Ready for pickup", "Show collection code " + (tr == null || tr.collectionCode() == null ? "\u2014" : tr.collectionCode())
                            + " at " + (storeName == null ? "the store" : storeName) + "."}
                    : new String[]{"Out for delivery", tr != null && tr.driver() != null
                            ? tr.driver().name() + " (" + (tr.driver().vehicle() == null ? "van" : tr.driver().vehicle()) + ") is on the way."
                            : "Your order is on the way."};
            case "delivered" -> pickup
                    ? new String[]{"Collected", "Collected at " + (storeName == null ? "the store" : storeName) + "."}
                    : new String[]{"Delivered", "Delivered to " + (o.address() == null ? "your address"
                            : Stream.of(o.address().line1(), o.address().postcode()).filter(x -> x != null && !x.isBlank())
                                    .collect(Collectors.joining(", "))) + "."};
            case "canceled" -> new String[]{"Canceled", "customer".equals(h.by())
                    ? "You canceled this order" + (note == null ? "." : ": " + note)
                    : "Canceled by DailyMarket" + (note == null ? "." : ": " + note)};
            default -> null;
        };
    }

    private TrackingInfo.Estimate estimate(OrderClient.OrderView o, Shipment s, OrderClient.Fulfilment f, String status,
                                           boolean pickup, PickupStore store, String slot, LocalDate today, ZoneId tz) {
        if ("canceled".equals(status)) {
            OrderClient.Refund r = o == null || o.refunds() == null || o.refunds().isEmpty() ? null : o.refunds().getFirst();
            return new TrackingInfo.Estimate("Order canceled", r == null ? "This order will not be delivered."
                    : "Refund of RM" + money(r.amount()) + ("processing".equals(r.status()) ? " in progress (3\u20137 working days)." : " completed."), null, null);
        }
        if ("delivered".equals(status)) {
            OffsetDateTime when = s != null && s.getDeliveredAt() != null ? s.getDeliveredAt() : o == null ? null : o.deliveredAt();
            return new TrackingInfo.Estimate(pickup ? "Collected" : "Delivered", when == null ? "" : when(when, tz), null, null);
        }
        boolean inTransit = "in_transit".equals(status);
        LocalDate date = f == null ? null : f.date();
        if (pickup) {
            return new TrackingInfo.Estimate(inTransit ? "Ready for pickup" : "Pickup",
                    (date == null ? "Pickup day" : LONG_DAY.format(date)) + (slot == null ? "" : ", " + slot) + DOT
                            + (store == null ? "DailyMart" : store.getName()), date, slot);
        }
        if (f != null && DeliveryMethod.EXPRESS.equalsIgnoreCase(f.method())) {
            return new TrackingInfo.Estimate(inTransit ? "Arriving soon" : "Arriving today", "Within 4 hours of dispatch", date, "Within 4 hours");
        }
        if (date == null) {
            OffsetDateTime created = o != null ? o.createdAt() : s == null ? null : s.getCreatedAt();
            date = inTransit || created == null ? today : created.atZoneSameInstant(tz).toLocalDate().plusDays(1);
        }
        String window = slot == null ? "9 am \u2013 6 pm" : slot;
        boolean isToday = date.equals(today);
        String title = inTransit && isToday ? "Arriving today" : inTransit ? "On the way" : "Estimated delivery";
        return new TrackingInfo.Estimate(title, (isToday ? "Today" : LONG_DAY.format(date)) + ", " + window, date, window);
    }

    private Object details(OrderClient.OrderView o, OrderClient.Fulfilment f, boolean pickup, PickupStore store, String slot) {
        if (o == null) return null;
        OrderClient.Contact c = o.contact();
        if (pickup) {
            return new TrackingInfo.PickupDetails(store == null ? null : mapper.toStoreView(store), c == null ? null : c.fullName(),
                    f == null ? null : f.date(), slot);
        }
        OrderClient.Address a = o.address();
        String address = a == null ? null : Stream.of(a.line1(), a.line2(), a.city(), a.postcode())
                .filter(x -> x != null && !x.isBlank()).collect(Collectors.joining(", "));
        String recipient = Stream.of(a != null && a.fullName() != null ? a.fullName() : c == null ? null : c.fullName(),
                        a != null && a.phone() != null ? a.phone() : c == null ? null : c.phone())
                .filter(x -> x != null && !x.isBlank()).collect(Collectors.joining(DOT));
        String methodName = f == null || f.method() == null ? null
                : methods.findByCode(f.method()).map(DeliveryMethod::getName).orElse(f.method());
        String zone = f == null || f.postcode() == null || !f.postcode().matches("^[0-9]{5}$") ? null
                : lookup.zoneFor(f.postcode()).map(z -> z.getCode() + DOT + z.getName()).orElse(null);
        return new TrackingInfo.DeliveryDetails(address, recipient,
                methodName == null ? null : methodName + (slot == null ? "" : DOT + slot), zone);
    }

    /** "Tue 25 Nov, 9:05 am" in the shop's time zone. */
    static String when(OffsetDateTime at, ZoneId tz) {
        String s = WHEN.format(at.atZoneSameInstant(tz));
        return s.substring(0, s.length() - 2) + s.substring(s.length() - 2).toLowerCase(Locale.ROOT);
    }

    private static String money(BigDecimal amount) {
        return amount == null ? "0.00" : amount.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
    }
}