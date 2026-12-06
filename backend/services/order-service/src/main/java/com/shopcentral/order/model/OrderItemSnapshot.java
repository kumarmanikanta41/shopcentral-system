package com.shopcentral.order.model;

public record OrderItemSnapshot(
        long productId,
        long productVariantId,
        String productName,
        String sku,
        int quantity,
        long unitPriceMinor,
        long discountMinor,
        long taxMinor,
        long lineTotalMinor) {
}
