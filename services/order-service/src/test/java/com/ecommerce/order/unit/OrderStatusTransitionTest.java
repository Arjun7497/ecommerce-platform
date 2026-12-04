package com.ecommerce.order.unit;

import com.ecommerce.order.model.Order.OrderStatus;
import org.junit.jupiter.api.Test;

import static com.ecommerce.order.model.Order.OrderStatus.*;
import static org.assertj.core.api.Assertions.assertThat;

class OrderStatusTransitionTest {

    @Test
    void allowsForwardFlow() {
        assertThat(PENDING.canTransitionTo(CONFIRMED)).isTrue();
        assertThat(CONFIRMED.canTransitionTo(SHIPPED)).isTrue();
        assertThat(SHIPPED.canTransitionTo(DELIVERED)).isTrue();
        assertThat(PENDING.canTransitionTo(CANCELLED)).isTrue();
    }

    @Test
    void terminalStatesAllowNothing() {
        for (OrderStatus next : OrderStatus.values()) {
            assertThat(DELIVERED.canTransitionTo(next)).isFalse();
            assertThat(CANCELLED.canTransitionTo(next)).isFalse();
        }
    }

    @Test
    void rejectsSkipsAndBackwardMoves() {
        assertThat(PENDING.canTransitionTo(DELIVERED)).isFalse();
        assertThat(SHIPPED.canTransitionTo(CANCELLED)).isFalse();
        assertThat(SHIPPED.canTransitionTo(PENDING)).isFalse();
    }
}
