package com.shopcentral.order.client;

import java.time.Instant;

public interface InventoryClient {
    void reserve(long variantId, long orderId, int quantity, Instant expiresAt);

    void commitOrder(long orderId);

    void releaseOrder(long orderId);
}
