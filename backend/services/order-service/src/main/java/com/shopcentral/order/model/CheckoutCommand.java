package com.shopcentral.order.model;

import java.time.Instant;
import java.util.List;

public record CheckoutCommand(
        long userId,
        String orderNumber,
        String currencyCode,
        long subtotalMinor,
        AddressSnapshot shippingAddress,
        List<OrderItemSnapshot> items,
        String idempotencyKey,
        byte[] requestHash,
        Instant expiresAt) {
}
