package com.shopcentral.product.inventory;

import java.time.Instant;

public final class InventoryModels {
    private InventoryModels() {}

    public record InventoryView(long variantId, int onHandQuantity, int reservedQuantity,
                                int availableQuantity, int lowStockThreshold, long rowVersion) {}

    public record InventoryAdjustmentRequest(Integer delta, Integer lowStockThreshold) {}

    public record ReservationRequest(Long variantId, Long orderId, Integer quantity, Instant expiresAt) {}

    public record ReservationView(long reservationId, long variantId, long orderId, int quantity,
                                  String status, Instant expiresAt) {}
}
