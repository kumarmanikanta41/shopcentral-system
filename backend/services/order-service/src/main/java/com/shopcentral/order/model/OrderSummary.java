package com.shopcentral.order.model;

import java.time.Instant;

public record OrderSummary(
        long id,
        String orderNumber,
        long userId,
        OrderStatus status,
        String currencyCode,
        long subtotalMinor,
        long discountMinor,
        long taxMinor,
        long shippingMinor,
        long totalMinor,
        Instant placedAt) {
}
