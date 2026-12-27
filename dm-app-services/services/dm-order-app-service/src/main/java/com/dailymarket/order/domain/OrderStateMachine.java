package com.dailymarket.order.domain;

import com.dailymarket.platform.error.ApiException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The order life cycle: ordered → confirmed → packed → in_transit → delivered, or canceled before it leaves the
 * store. Staff move one stage at a time; events may skip ahead ({@link #path}) and stale events are ignored.
 */
public final class OrderStateMachine {

    private static final Map<OrderStatus, Set<OrderStatus>> NEXT = new EnumMap<>(OrderStatus.class);

    static {
        NEXT.put(OrderStatus.PENDING_PAYMENT, EnumSet.of(OrderStatus.ORDERED, OrderStatus.CANCELED));
        NEXT.put(OrderStatus.ORDERED, EnumSet.of(OrderStatus.CONFIRMED, OrderStatus.CANCELED));
        NEXT.put(OrderStatus.CONFIRMED, EnumSet.of(OrderStatus.PACKED, OrderStatus.CANCELED));
        NEXT.put(OrderStatus.PACKED, EnumSet.of(OrderStatus.IN_TRANSIT, OrderStatus.CANCELED));
        NEXT.put(OrderStatus.IN_TRANSIT, EnumSet.of(OrderStatus.DELIVERED));
        NEXT.put(OrderStatus.DELIVERED, EnumSet.noneOf(OrderStatus.class));
        NEXT.put(OrderStatus.CANCELED, EnumSet.noneOf(OrderStatus.class));
    }

    /** States a customer may cancel from (the order_summaries.can_cancel rule). */
    private static final Set<OrderStatus> CUSTOMER_CANCELABLE =
            EnumSet.of(OrderStatus.PENDING_PAYMENT, OrderStatus.ORDERED, OrderStatus.CONFIRMED);

    /** States in which packing adjustments are allowed. */
    private static final Set<OrderStatus> ADJUSTABLE = EnumSet.of(OrderStatus.ORDERED, OrderStatus.CONFIRMED, OrderStatus.PACKED);

    private static final List<OrderStatus> FORWARD = List.of(OrderStatus.PENDING_PAYMENT, OrderStatus.ORDERED,
            OrderStatus.CONFIRMED, OrderStatus.PACKED, OrderStatus.IN_TRANSIT, OrderStatus.DELIVERED);

    private OrderStateMachine() {}

    public static boolean canMove(OrderStatus from, OrderStatus to) {
        return NEXT.getOrDefault(from, Set.of()).contains(to);
    }

    /** Throws 409 BAD_TRANSITION unless {@code from → to} is a single allowed step. */
    public static void requireMove(OrderStatus from, OrderStatus to) {
        if (!canMove(from, to)) {
            throw ApiException.conflict("BAD_TRANSITION",
                    "That status change is not allowed (" + from.dbValue() + " → " + to.dbValue() + ").");
        }
    }

    public static boolean customerCanCancel(OrderStatus s) {
        return CUSTOMER_CANCELABLE.contains(s);
    }

    public static boolean canAdjust(OrderStatus s) {
        return ADJUSTABLE.contains(s);
    }

    public static boolean isFinal(OrderStatus s) {
        return s == OrderStatus.DELIVERED || s == OrderStatus.CANCELED;
    }

    /**
     * The forward steps from {@code from} to {@code to} (exclusive of from), for events that report a later stage
     * than the one we know (e.g. "delivered" while we still say "packed"). Empty when {@code to} is not ahead:
     * the event is stale or a duplicate and must be ignored.
     */
    public static List<OrderStatus> path(OrderStatus from, OrderStatus to) {
        int a = FORWARD.indexOf(from);
        int b = FORWARD.indexOf(to);
        if (a < 0 || b < 0 || b <= a) return List.of();
        return new ArrayList<>(FORWARD.subList(a + 1, b + 1));
    }
}
