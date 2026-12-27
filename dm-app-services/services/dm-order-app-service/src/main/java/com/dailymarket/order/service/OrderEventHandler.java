package com.dailymarket.order.service;

import com.dailymarket.order.domain.Actor;
import com.dailymarket.order.domain.Order;
import com.dailymarket.order.domain.OrderStatus;
import com.dailymarket.order.domain.PaymentMethod;
import com.dailymarket.order.domain.PaymentStatus;
import com.dailymarket.order.repository.OrderFulfillmentRepository;
import com.dailymarket.order.repository.OrderRepository;
import com.dailymarket.platform.events.DeliveryEvents.ShipmentUpdatedEvent;
import com.dailymarket.platform.events.InventoryEvents.StockReservationFailedEvent;
import com.dailymarket.platform.events.PaymentEvents.PaymentAuthorizedEvent;
import com.dailymarket.platform.events.PaymentEvents.PaymentFailedEvent;
import com.dailymarket.platform.events.PaymentEvents.RefundCompletedEvent;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * What the saga consumers do (the listeners in {@code event/} only de-duplicate and parse). Every handler is
 * idempotent with respect to state: an event for a transition that already happened, or for a final order, is
 * ignored. Called inside the listener's transaction.
 */
@Service
@RequiredArgsConstructor
public class OrderEventHandler {

    private static final Logger log = LoggerFactory.getLogger(OrderEventHandler.class);

    private final OrderRepository orders;
    private final OrderFulfillmentRepository fulfillments;
    private final OrderLifecycle lifecycle;

    /**
     * PAYMENT_AUTHORIZED: online payment → paid and confirmed ("Paid via …"); cash on delivery → COD due, the order
     * stays "ordered" until staff confirm it (prototype).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void paymentAuthorized(PaymentAuthorizedEvent e) {
        Optional<Order> found = lock(e.orderId(), e.orderNumber());
        if (found.isEmpty()) return;
        Order o = found.get();
        if (o.getStatus() == OrderStatus.CANCELED) {
            log.info("Payment authorised for canceled order {}: dm-payment-app-service voids it on ORDER_CANCELED", o.getOrderNumber());
            return;
        }
        if ("cod".equalsIgnoreCase(e.method())) {
            if (o.getPaymentStatus() == PaymentStatus.UNPAID || o.getPaymentStatus() == PaymentStatus.FAILED) {
                o.setPaymentMethod(PaymentMethod.COD);
                o.setPaymentStatus(PaymentStatus.COD_DUE);
            }
            return;
        }
        if (o.getPaymentStatus() == PaymentStatus.UNPAID || o.getPaymentStatus() == PaymentStatus.FAILED
                || o.getPaymentStatus() == PaymentStatus.COD_DUE) {
            o.setPaymentStatus(PaymentStatus.PAID);
            o.setPaidAt(at(e.occurredAt()));
        }
        lifecycle.advanceTo(o, OrderStatus.CONFIRMED, Actor.SYSTEM,
                "Paid via " + OrderLabels.payment(o.getPaymentMethod(), o.getPaymentProvider()));
    }

    /**
     * PAYMENT_FAILED: the order is kept as Unpaid ("Payment was not completed. Your order is saved as Unpaid.") so the
     * shopper can try again or choose another method; it is never canceled here.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void paymentFailed(PaymentFailedEvent e) {
        lock(e.orderId(), e.orderNumber()).ifPresent(o -> {
            if (o.getStatus() != OrderStatus.ORDERED && o.getStatus() != OrderStatus.PENDING_PAYMENT) return;   // late / stale
            if (o.getPaymentStatus() == PaymentStatus.UNPAID) o.setPaymentStatus(PaymentStatus.FAILED);
        });
    }
    /** STOCK_RESERVATION_FAILED → canceled with OUT_OF_STOCK (unless it already left the store). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void stockReservationFailed(StockReservationFailedEvent e) {
        lock(e.orderId(), e.orderNumber()).ifPresent(o -> {
            if (o.getStatus() == OrderStatus.PACKED) return;   // packed = stock was found after all
            lifecycle.cancelIfPossible(o, "OUT_OF_STOCK: some items could not be reserved", Actor.SYSTEM);
        });
    }

    /** SHIPMENT_UPDATED → in_transit (out for delivery / ready for pickup) or delivered. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void shipmentUpdated(ShipmentUpdatedEvent e) {
        OrderStatus target = switch (e.status() == null ? "" : e.status()) {
            case "out_for_delivery", "ready_for_pickup" -> OrderStatus.IN_TRANSIT;
            case "delivered" -> OrderStatus.DELIVERED;
            default -> null;
        };
        lock(e.orderId(), e.orderNumber()).ifPresent(o -> {
            if (e.shipmentId() != null) {
                fulfillments.findById(o.getId()).filter(f -> f.getShipmentId() == null).ifPresent(f -> f.setShipmentId(e.shipmentId()));
            }
            if (target == null) return;
            Actor actor = e.driverName() == null ? Actor.SYSTEM : Actor.driver(e.driverName());
            String note = "ready_for_pickup".equals(e.status()) ? "Ready for pickup" : null;
            if (!lifecycle.advanceTo(o, target, actor, note)) {
                log.debug("Ignoring stale shipment update {} for {} ({})", e.status(), o.getOrderNumber(), o.getStatus().dbValue());
            }
        });
    }

    /** REFUND_COMPLETED → payment status partially_refunded / refunded (the refund list comes from dm-payment-app-service). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void refundCompleted(RefundCompletedEvent e) {
        lock(e.orderId(), e.orderNumber()).ifPresent(o -> {
            if (o.getPaymentStatus() == PaymentStatus.REFUNDED) return;
            boolean full = o.getStatus() == OrderStatus.CANCELED
                    || (e.amount() != null && e.amount().compareTo(o.amountDue()) >= 0);
            if (o.getPaymentStatus() == PaymentStatus.UNPAID && o.getPaidAt() == null) return;   // nothing was collected
            o.setPaymentStatus(full ? PaymentStatus.REFUNDED : PaymentStatus.PARTIALLY_REFUNDED);
        });
    }

    private Optional<Order> lock(Long orderId, String orderNumber) {
        Optional<Order> o = orderId != null ? orders.lockById(orderId) : Optional.empty();
        if (o.isEmpty() && orderNumber != null) o = orders.lockByOrderNumber(orderNumber);
        if (o.isEmpty()) log.warn("Event for unknown order {} / {}", orderId, orderNumber);
        return o;
    }

    private static OffsetDateTime at(Instant i) {
        return (i == null ? Instant.now() : i).atOffset(ZoneOffset.UTC);
    }
}
