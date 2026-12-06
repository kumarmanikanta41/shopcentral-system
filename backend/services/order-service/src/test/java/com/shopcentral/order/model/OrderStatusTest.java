package com.shopcentral.order.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class OrderStatusTest {
    @Test
    void lifecycleAllowsOnlyAdjacentForwardTransitionsAndPreShipmentCancellation() {
        assertThat(OrderStatus.PENDING.mayTransitionTo(OrderStatus.CONFIRMED)).isTrue();
        assertThat(OrderStatus.PENDING.mayTransitionTo(OrderStatus.PAID)).isFalse();
        assertThat(OrderStatus.CONFIRMED.mayTransitionTo(OrderStatus.PAID)).isTrue();
        assertThat(OrderStatus.PAID.mayTransitionTo(OrderStatus.SHIPPED)).isTrue();
        assertThat(OrderStatus.SHIPPED.mayTransitionTo(OrderStatus.CANCELLED)).isFalse();
        assertThat(OrderStatus.PENDING.mayTransitionTo(OrderStatus.CANCELLED)).isTrue();
        assertThat(OrderStatus.CONFIRMED.mayTransitionTo(OrderStatus.CANCELLED)).isTrue();
        assertThat(OrderStatus.PAID.mayTransitionTo(OrderStatus.CANCELLED)).isFalse();
        assertThat(OrderStatus.PAID.mayBeCancelledByCustomer()).isFalse();
        assertThat(OrderStatus.DELIVERED.mayTransitionTo(OrderStatus.CANCELLED)).isFalse();
        assertThat(OrderStatus.CANCELLED.mayTransitionTo(OrderStatus.PENDING)).isFalse();
    }
}
