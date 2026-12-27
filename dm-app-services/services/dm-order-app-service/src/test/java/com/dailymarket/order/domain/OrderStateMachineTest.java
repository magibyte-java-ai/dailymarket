package com.dailymarket.order.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.dailymarket.platform.error.ApiException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class OrderStateMachineTest {

    @ParameterizedTest
    @CsvSource({
            "ordered,confirmed,true", "confirmed,packed,true", "packed,in_transit,true", "in_transit,delivered,true",
            "ordered,canceled,true", "confirmed,canceled,true", "packed,canceled,true", "pending_payment,ordered,true",
            "ordered,packed,false", "in_transit,canceled,false", "delivered,canceled,false", "canceled,ordered,false",
            "delivered,in_transit,false", "confirmed,ordered,false"})
    void singleSteps(String from, String to, boolean allowed) {
        assertThat(OrderStateMachine.canMove(OrderStatus.of(from), OrderStatus.of(to))).isEqualTo(allowed);
    }

    @Test
    void badTransitionIs409() {
        assertThatThrownBy(() -> OrderStateMachine.requireMove(OrderStatus.DELIVERED, OrderStatus.PACKED))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).reason()).isEqualTo("BAD_TRANSITION"));
    }

    @Test
    void customerCancelOnlyBeforePacking() {
        assertThat(OrderStateMachine.customerCanCancel(OrderStatus.ORDERED)).isTrue();
        assertThat(OrderStateMachine.customerCanCancel(OrderStatus.CONFIRMED)).isTrue();
        assertThat(OrderStateMachine.customerCanCancel(OrderStatus.PACKED)).isFalse();
        assertThat(OrderStateMachine.customerCanCancel(OrderStatus.CANCELED)).isFalse();
    }

    @Test
    void eventsWalkForwardAndIgnoreStaleUpdates() {
        assertThat(OrderStateMachine.path(OrderStatus.PACKED, OrderStatus.DELIVERED))
                .containsExactly(OrderStatus.IN_TRANSIT, OrderStatus.DELIVERED);
        assertThat(OrderStatus.CONFIRMED).isIn(OrderStateMachine.path(OrderStatus.PENDING_PAYMENT, OrderStatus.CONFIRMED));
        assertThat(OrderStateMachine.path(OrderStatus.DELIVERED, OrderStatus.IN_TRANSIT)).isEmpty();
        assertThat(OrderStateMachine.path(OrderStatus.CONFIRMED, OrderStatus.CONFIRMED)).isEmpty();
        assertThat(OrderStateMachine.path(OrderStatus.CANCELED, OrderStatus.CONFIRMED)).isEqualTo(List.of());
    }

    @Test
    void adjustmentsLockedOnceOutForDelivery() {
        assertThat(OrderStateMachine.canAdjust(OrderStatus.PACKED)).isTrue();
        assertThat(OrderStateMachine.canAdjust(OrderStatus.IN_TRANSIT)).isFalse();
    }
}
