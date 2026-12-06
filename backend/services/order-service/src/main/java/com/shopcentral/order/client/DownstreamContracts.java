package com.shopcentral.order.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.util.List;

public final class DownstreamContracts {
    private DownstreamContracts() {
    }

    public record DataEnvelope<T>(Boolean success, T data, String timestamp, String requestId) {
    }

    public record CartData(long cartId, String currencyCode, List<CartItem> items) {
    }

    public record CartItem(long itemId, @JsonProperty("variantId") long productVariantId, int quantity) {
    }

    public record ProductVariant(
            long productId,
            @JsonProperty("variantId") long productVariantId,
            String productName,
            String sku,
            long unitPriceMinor,
            String currencyCode,
            boolean active,
            boolean available) {
    }

    public record InventoryReservation(
            long reservationId,
            long variantId,
            long orderId,
            int quantity,
            String status,
            Instant expiresAt) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ShippingAddress(
            String recipientName,
            String phoneE164,
            String addressLine1,
            String addressLine2,
            String locality,
            String administrativeArea,
            String postalCode,
            String countryCode) {
    }
}
