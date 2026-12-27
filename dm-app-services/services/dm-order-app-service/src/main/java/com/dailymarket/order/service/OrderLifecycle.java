package com.dailymarket.order.service;

import com.dailymarket.order.domain.Actor;
import com.dailymarket.order.domain.Order;
import com.dailymarket.order.domain.OrderItem;
import com.dailymarket.order.domain.OrderStateMachine;
import com.dailymarket.order.domain.OrderStatus;
import com.dailymarket.order.domain.OrderStatusHistory;
import com.dailymarket.order.domain.PaymentMethod;
import com.dailymarket.order.domain.PaymentStatus;
import com.dailymarket.order.repository.CheckoutSagaRepository;
import com.dailymarket.order.repository.OrderItemRepository;
import com.dailymarket.order.repository.OrderStatusHistoryRepository;
import com.dailymarket.platform.events.EventTypes;
import com.dailymarket.platform.events.OrderEvents.OrderCanceledEvent;
import com.dailymarket.platform.events.OrderEvents.OrderDeliveredEvent;
import com.dailymarket.platform.events.OrderEvents.OrderStatusChangedEvent;
import com.dailymarket.platform.persistence.outbox.OutboxPublisher;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Every status change goes through here (staff, customer cancel, Kafka consumers): validates the move, writes
 * order_status_history, updates the saga and publishes ORDER_STATUS_CHANGED (+ ORDER_DELIVERED / ORDER_CANCELED)
 * through the outbox, all in the caller's transaction.
 */
@Component
@RequiredArgsConstructor
public class OrderLifecycle {

    public static final String AGGREGATE = "order";

    private final OrderStatusHistoryRepository history;
    private final OrderItemRepository items;
    private final CheckoutSagaRepository sagas;
    private final OutboxPublisher outbox;
    private final Clock clock;

    /** One validated step (409 BAD_TRANSITION otherwise). */
    @Transactional(propagation = Propagation.MANDATORY)
    public void move(Order o, OrderStatus to, Actor actor, String note) {
        OrderStateMachine.requireMove(o.getStatus(), to);
        apply(o, to, actor, note);
    }

    /**
     * Event path: walks forward to {@code target} (e.g. packed → in_transit → delivered). Returns false and changes
     * nothing when the order is already there or past it, or final (stale / duplicate event).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean advanceTo(Order o, OrderStatus target, Actor actor, String note) {
        if (OrderStateMachine.isFinal(o.getStatus())) return false;
        List<OrderStatus> steps = OrderStateMachine.path(o.getStatus(), target);
        if (steps.isEmpty()) return false;
        for (OrderStatus s : steps) {
            apply(o, s, actor, s == target ? note : null);
        }
        return true;
    }

    /** Cancels if still allowed; returns false (no change) for orders already past packing or final. */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean cancelIfPossible(Order o, String reason, Actor actor) {
        if (!OrderStateMachine.canMove(o.getStatus(), OrderStatus.CANCELED)) return false;
        o.setCancelReason(reason);
        apply(o, OrderStatus.CANCELED, actor, reason);
        return true;
    }

    private void apply(Order o, OrderStatus to, Actor actor, String note) {
        OrderStatus from = o.getStatus();
        OffsetDateTime now = OffsetDateTime.now(clock);
        o.setStatus(to);
        o.setStatusChangedAt(now);
        if (to == OrderStatus.CANCELED && o.getCancelReason() == null) {
            o.setCancelReason(note == null || note.isBlank() ? "Canceled" : note);
        }
        history.save(OrderStatusHistory.of(o.getId(), from, to, actor, note));
        outbox.publish(AGGREGATE, o.getId(), EventTypes.ORDER_STATUS_CHANGED, new OrderStatusChangedEvent(
                o.getId(), o.getOrderNumber(), o.getCustomerId(), from.dbValue(), to.dbValue(),
                actor.type().dbValue(), actor.id(), note, now.toInstant()));
        switch (to) {
            case CONFIRMED -> sagas.findByOrderId(o.getId()).ifPresent(s -> s.complete());
            case DELIVERED -> {
                if (o.getPaymentMethod() == PaymentMethod.COD && o.getPaymentStatus() == PaymentStatus.COD_DUE) {
                    o.setPaymentStatus(PaymentStatus.COD_COLLECTED);
                }
                List<Long> productIds = items.findByOrderIdOrderByLineNumber(o.getId()).stream()
                        .map(OrderItem::getProductId).distinct().toList();
                outbox.publish(AGGREGATE, o.getId(), EventTypes.ORDER_DELIVERED, new OrderDeliveredEvent(
                        o.getId(), o.getOrderNumber(), o.getCustomerId(), o.amountDue(), o.getPointsToEarn(),
                        productIds, now.toInstant()));
            }
            case CANCELED -> {
                sagas.findByOrderId(o.getId()).ifPresent(s -> s.fail(o.getCancelReason()));
                outbox.publish(AGGREGATE, o.getId(), EventTypes.ORDER_CANCELED, new OrderCanceledEvent(
                        o.getId(), o.getOrderNumber(), o.getCustomerId(), o.getCancelReason(),
                        o.getPaymentMethod().dbValue(), o.getPointsRedeemed(), o.getWalletAmount(), o.getCouponCode(),
                        now.toInstant()));
            }
            default -> { }
        }
    }
}
