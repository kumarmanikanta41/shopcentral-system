package com.shopcentral.order.model;

import java.time.Instant;

public record CheckoutRecord(byte[] requestHash, Long orderId, Instant expiresAt) {
}
