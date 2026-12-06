package com.shopcentral.order.model;

public enum OrderStatus {
    PENDING,
    CONFIRMED,
    PAID,
    SHIPPED,
    DELIVERED,
    CANCELLED;

    public boolean mayTransitionTo(OrderStatus next) {
        if (next == CANCELLED) {
            return this == PENDING || this == CONFIRMED;
        }
        return switch (this) {
            case PENDING -> next == CONFIRMED;
            case CONFIRMED -> next == PAID;
            case PAID -> next == SHIPPED;
            case SHIPPED -> next == DELIVERED;
            case DELIVERED, CANCELLED -> false;
        };
    }

    public boolean mayBeCancelledByCustomer() {
        return this == PENDING || this == CONFIRMED;
    }
}
