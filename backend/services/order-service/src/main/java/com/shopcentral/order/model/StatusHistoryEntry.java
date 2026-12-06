package com.shopcentral.order.model;

import java.time.Instant;

public record StatusHistoryEntry(
        OrderStatus fromStatus,
        OrderStatus toStatus,
        Long changedByUserId,
        String reason,
        Instant changedAt) {
}
