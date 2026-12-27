package com.dailymarket.delivery.service;

import com.dailymarket.delivery.domain.DeliveryMethod;
import com.dailymarket.delivery.domain.DeliveryZone;
import com.dailymarket.delivery.domain.Driver;
import com.dailymarket.delivery.domain.PickupStore;
import com.dailymarket.delivery.domain.Shipment;
import com.dailymarket.delivery.domain.ShipmentStatus;
import com.dailymarket.delivery.domain.TimeSlot;
import com.dailymarket.delivery.domain.TrackingEvent;
import com.dailymarket.delivery.dto.AssignDriverRequest;
import com.dailymarket.delivery.dto.ShipmentResponse;
import com.dailymarket.delivery.dto.ShipmentStatusRequest;
import com.dailymarket.delivery.dto.TrackingInfo;
import com.dailymarket.delivery.mapper.DeliveryMapper;
import com.dailymarket.delivery.repository.DeliveryMethodRepository;
import com.dailymarket.delivery.repository.DriverRepository;
import com.dailymarket.delivery.repository.PickupStoreRepository;
import com.dailymarket.delivery.repository.ShipmentRepository;
import com.dailymarket.delivery.repository.TrackingEventRepository;
import com.dailymarket.platform.error.ApiException;
import com.dailymarket.platform.events.DeliveryEvents.ShipmentUpdatedEvent;
import com.dailymarket.platform.events.EventTypes;
import com.dailymarket.platform.events.OrderEvents;
import com.dailymarket.platform.persistence.audit.AdminAudit;
import com.dailymarket.platform.persistence.jpa.DbEnum;
import com.dailymarket.platform.persistence.outbox.OutboxPublisher;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Shipments: created from ORDER_PLACED, moved on by order status changes and by staff, canceled with the order.
 * Every status change adds a tracking event and publishes ShipmentUpdatedEvent through the outbox.
 */
@Service
public class ShipmentService {

    private static final Logger log = LoggerFactory.getLogger(ShipmentService.class);
    private static final String CODE_CHARS = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final ShipmentRepository shipments;
    private final TrackingEventRepository events;
    private final DeliveryMethodRepository methods;
    private final PickupStoreRepository stores;
    private final DriverRepository drivers;
    private final SlotBookingService slots;
    private final DeliveryLookup lookup;
    private final OutboxPublisher outbox;
    private final AdminAudit audit;
    private final DeliveryMapper mapper;
    private final Clock clock;

    public ShipmentService(ShipmentRepository shipments, TrackingEventRepository events, DeliveryMethodRepository methods,
                           PickupStoreRepository stores, DriverRepository drivers, SlotBookingService slots,
                           DeliveryLookup lookup, OutboxPublisher outbox, AdminAudit audit, DeliveryMapper mapper, Clock clock) {
        this.shipments = shipments;
        this.events = events;
        this.methods = methods;
        this.stores = stores;
        this.drivers = drivers;
        this.slots = slots;
        this.lookup = lookup;
        this.outbox = outbox;
        this.audit = audit;
        this.mapper = mapper;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ events

    /** ORDER_PLACED: book the slot (SLOT_FULL refuses) and create the shipment with its tracking number. */
    @Transactional
    public Shipment onOrderPlaced(OrderEvents.OrderCreatedEvent e) {
        Optional<Shipment> existing = shipments.findByOrderId(e.orderId());
        if (existing.isPresent()) return existing.get();
        OrderEvents.Fulfilment f = e.fulfilment();
        if (f == null) throw new IllegalArgumentException("Order " + e.orderNumber() + " has no fulfilment");
        boolean pickup = "pickup".equalsIgnoreCase(f.type()) || DeliveryMethod.PICKUP.equalsIgnoreCase(f.method());
        DeliveryMethod method = methods.findByCode(f.method() != null ? f.method() : pickup ? DeliveryMethod.PICKUP : DeliveryMethod.STANDARD)
                .orElseThrow(() -> new IllegalArgumentException("Unknown delivery method " + f.method()));

        PickupStore store = null;
        if (pickup) {
            store = Optional.ofNullable(f.pickupStoreId())
                    .flatMap(id -> stores.findById(id).or(() -> stores.findByInventoryStoreId(id)))
                    .or(() -> stores.findByActiveTrueOrderByNameAsc().stream().findFirst())
                    .orElseThrow(() -> new IllegalArgumentException("No pickup store for " + e.orderNumber()));
        }
        Long zoneId = f.zoneId();
        if (zoneId == null && f.postcode() != null && f.postcode().matches("^[0-9]{5}$")) {
            zoneId = lookup.zoneFor(f.postcode()).map(DeliveryZone::getId).orElse(null);
        }
        if (zoneId == null && store != null) zoneId = lookup.zoneOf(store).map(DeliveryZone::getId).orElse(null);

        ZoneId tz = lookup.timezone();
        Optional<TimeSlot> slot = lookup.slot(method, f.slotCode());
        if (method.isSlotted() && f.date() != null && f.slotCode() != null) {
            if (zoneId == null) throw new IllegalArgumentException("No zone for the slot of " + e.orderNumber());
            slots.book(e.orderId(), zoneId, method, f.date(), f.slotCode());
        }

        Shipment s = new Shipment();
        s.setOrderId(e.orderId());
        s.setOrderNumber(e.orderNumber());
        s.setTrackingNumber(trackingNumber(e.orderNumber(), e.orderId(), pickup));
        s.setDeliveryMethodId(method.getId());
        if (store != null) {
            s.setPickupStoreId(store.getId());
            s.setCollectionCode(collectionCode());
        }
        eta(s, method, f.date(), slot.orElse(null), tz);
        s = shipments.save(s);
        events.save(new TrackingEvent(s.getId(), "created", "Order received",
                pickup ? "We'll let you know when your order is ready at " + store.getName() + "."
                       : "We've received your order and will start packing soon."));
        publish(s, ShipmentStatus.CREATED.eventStatus());
        return s;
    }

    /** ORDER_CANCELED: release the slot and cancel the shipment (stored as failed, the schema has no canceled status). */
    @Transactional
    public void onOrderCanceled(OrderEvents.OrderCanceledEvent e) {
        boolean released = slots.release(e.orderId());
        shipments.findByOrderId(e.orderId()).ifPresent(s -> {
            if (s.getStatus() == ShipmentStatus.DELIVERED) {
                log.warn("Order {} canceled after delivery; shipment kept", e.orderNumber());
                return;
            }
            s.setStatus(ShipmentStatus.FAILED);
            events.save(new TrackingEvent(s.getId(), "canceled", "Order canceled",
                    e.reason() == null ? "This order was canceled." : "This order was canceled: " + e.reason()));
            publish(s, "canceled");
        });
        log.info("Order {} canceled: slot released={}", e.orderNumber(), released);
    }

    /** ORDER_STATUS_CHANGED: packed → packed / ready for pickup, in_transit → out for delivery, delivered → delivered. */
    @Transactional
    public void onOrderStatusChanged(OrderEvents.OrderStatusChangedEvent e) {
        Shipment s = shipments.findByOrderId(e.orderId())
                .orElseThrow(() -> new IllegalStateException("No shipment yet for order " + e.orderNumber()));   // retried
        ShipmentStatus target = switch (e.toStatus() == null ? "" : e.toStatus()) {
            case "packed" -> s.isPickup() ? ShipmentStatus.READY_FOR_PICKUP : ShipmentStatus.PACKED;
            case "in_transit" -> s.isPickup() ? ShipmentStatus.READY_FOR_PICKUP : ShipmentStatus.OUT_FOR_DELIVERY;
            case "delivered" -> ShipmentStatus.DELIVERED;
            default -> null;
        };
        if (target == null || target == s.getStatus()) return;
        if (s.isPickup() && target == ShipmentStatus.READY_FOR_PICKUP && s.getStatus() == ShipmentStatus.CREATED) {
            move(s, ShipmentStatus.PACKED, null, null, false);
        }
        if (!s.getStatus().next(s.isPickup()).contains(target)) {
            log.info("Order {}: shipment {} can't go {} → {}; ignored", e.orderNumber(), s.getTrackingNumber(), s.getStatus(), target);
            return;
        }
        move(s, target, e.note(), null, true);
    }

    // ------------------------------------------------------------------ admin

    /** admin.orders.assignDriver. The schema has no "assigned" status: the event says assigned, the row keeps its status. */
    @Transactional
    public ShipmentResponse assignDriver(String orderNumber, AssignDriverRequest req) {
        Shipment s = shipments.findByOrderNumber(orderNumber).orElseThrow(() -> ApiException.notFound("Order", orderNumber));
        if (s.isPickup()) throw ApiException.businessRule("PICKUP_ORDER", "Pickup orders don't need a driver.");
        if (s.getStatus() == ShipmentStatus.DELIVERED || s.getStatus() == ShipmentStatus.FAILED) {
            throw ApiException.conflict("BAD_TRANSITION", "This order is already " + s.getStatus().dbValue().replace('_', ' ') + ".");
        }
        Driver d = drivers.findByPublicId(driverUuid(req.driverId())).filter(Driver::isActive)
                .orElseThrow(() -> ApiException.validation("driverId", "Unknown driver " + req.driverId()));
        Long previous = s.getDriverId();
        s.setDriverId(d.getId());
        events.save(new TrackingEvent(s.getId(), "assigned", "Driver assigned",
                d.getFullName() + (d.getVehicle() == null ? "" : " (" + d.getVehicle() + ")") + " will deliver your order."));
        publish(s, "assigned");
        audit.record("order.assign_driver", "order", s.getOrderNumber(),
                (previous == null ? "Assigned " : "Changed driver to ") + d.getFullName() + " on " + s.getOrderNumber(),
                Map.of("driverId", d.apiId(), "trackingNumber", s.getTrackingNumber()));
        return response(s);
    }

    /** Staff move a shipment on (out for delivery, delivered with proof, failed…). */
    @Transactional
    public ShipmentResponse updateStatus(String orderNumber, ShipmentStatusRequest req) {
        Shipment s = shipments.findByOrderNumber(orderNumber).orElseThrow(() -> ApiException.notFound("Order", orderNumber));
        ShipmentStatus target;
        try {
            target = DbEnum.fromValue(ShipmentStatus.class, req.status());
        } catch (IllegalArgumentException ex) {
            throw ApiException.validation("status", "Status should be one of packed, out_for_delivery, ready_for_pickup, delivered, failed");
        }
        if (target == ShipmentStatus.CREATED || !s.getStatus().next(s.isPickup()).contains(target)) {
            throw ApiException.conflict("BAD_TRANSITION", "That status change is not allowed.");
        }
        ShipmentStatus from = s.getStatus();
        move(s, target, req.note(), req.proofPhotoUrl(), true);
        audit.record("shipment.status", "order", s.getOrderNumber(),
                "Shipment " + s.getTrackingNumber() + ": " + from.dbValue() + " → " + target.dbValue(),
                req.note() == null ? Map.of() : Map.of("note", req.note()));
        return response(s);
    }

    // ------------------------------------------------------------------ helpers

    private void move(Shipment s, ShipmentStatus target, String note, String proof, boolean publish) {
        s.setStatus(target);
        Driver d = s.getDriverId() == null ? null : drivers.findById(s.getDriverId()).orElse(null);
        String title;
        String text;
        switch (target) {
            case PACKED -> {
                title = "Packed";
                text = "Your items were cut, cleaned and packed.";
            }
            case OUT_FOR_DELIVERY -> {
                title = "Out for delivery";
                text = d == null ? "Your order is on the way." : d.getFullName() + (d.getVehicle() == null ? "" : " (" + d.getVehicle() + ")") + " is on the way.";
            }
            case READY_FOR_PICKUP -> {
                title = "Ready for pickup";
                text = "Show collection code " + s.getCollectionCode() + " at the counter.";
            }
            case DELIVERED -> {
                s.setDeliveredAt(OffsetDateTime.now(clock));
                if (proof != null && !proof.isBlank()) s.setProofPhotoUrl(proof);
                title = s.isPickup() ? "Collected" : "Delivered";
                text = note != null && !note.isBlank() ? note : s.isPickup() ? "Collected at the store." : "Your order was delivered.";
            }
            case FAILED -> {
                title = "Delivery failed";
                text = note != null && !note.isBlank() ? note : "We couldn't deliver your order. We'll contact you to arrange another time.";
            }
            default -> {
                title = target.dbValue();
                text = note == null ? "" : note;
            }
        }
        events.save(new TrackingEvent(s.getId(), target.dbValue(), title, text));
        if (publish) publish(s, target.eventStatus());
    }

    private void publish(Shipment s, String status) {
        String driverName = s.getDriverId() == null ? null : drivers.findById(s.getDriverId()).map(Driver::getFullName).orElse(null);
        outbox.publish("shipment", s.getOrderId(), EventTypes.SHIPMENT_UPDATED, new ShipmentUpdatedEvent(
                s.getOrderId(), s.getOrderNumber(), s.getId(), status, s.getTrackingNumber(), driverName, Instant.now(clock)));
    }

    ShipmentResponse response(Shipment s) {
        Driver d = s.getDriverId() == null ? null : drivers.findById(s.getDriverId()).orElse(null);
        return new ShipmentResponse(s.getOrderNumber(), s.getStatus().dbValue(), new TrackingInfo.Tracking(
                s.getTrackingNumber(), s.getCarrier(), d == null ? null : mapper.toDriverView(d), s.getCollectionCode()));
    }

    /** DMX00888801 (delivery) / DMP00888803 (pickup): the order number's digits, zero-padded to 8. */
    static String trackingNumber(String orderNumber, Long orderId, boolean pickup) {
        String digits = orderNumber == null ? "" : orderNumber.replaceAll("\\D", "");
        if (digits.isEmpty()) digits = String.valueOf(orderId);
        return "DM" + (pickup ? "P" : "X") + "0".repeat(Math.max(0, 8 - digits.length())) + digits;
    }

    static String collectionCode() {
        StringBuilder b = new StringBuilder(4);
        for (int i = 0; i < 4; i++) b.append(CODE_CHARS.charAt(RANDOM.nextInt(CODE_CHARS.length())));
        return b.toString();
    }

    private void eta(Shipment s, DeliveryMethod method, LocalDate date, TimeSlot slot, ZoneId tz) {
        ZonedDateTime now = ZonedDateTime.now(clock.withZone(tz));
        if (DeliveryMethod.EXPRESS.equals(method.getCode())) {
            s.setEtaFrom(now.toOffsetDateTime());
            s.setEtaTo(now.plusHours(4).toOffsetDateTime());
            return;
        }
        LocalDate day = date != null ? date : now.toLocalDate().plusDays(1);
        LocalTime from = slot != null ? slot.getStartsAt() : LocalTime.of(9, 0);
        LocalTime to = slot != null ? slot.getEndsAt() : LocalTime.of(18, 0);
        s.setEtaFrom(day.atTime(from).atZone(tz).toOffsetDateTime());
        s.setEtaTo(day.atTime(to).atZone(tz).toOffsetDateTime());
    }

    static UUID driverUuid(String id) {
        String raw = id == null ? "" : id.trim();
        if (raw.startsWith("drv_")) raw = raw.substring(4);
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException e) {
            throw ApiException.validation("driverId", "Unknown driver " + id);
        }
    }
}