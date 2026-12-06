package com.shopcentral.order.model;

public record AddressSnapshot(
        String recipientName,
        String phoneE164,
        String addressLine1,
        String addressLine2,
        String locality,
        String administrativeArea,
        String postalCode,
        String countryCode) {
}
