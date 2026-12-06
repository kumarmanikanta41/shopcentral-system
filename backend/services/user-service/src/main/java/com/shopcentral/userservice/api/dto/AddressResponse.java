package com.shopcentral.userservice.api.dto;

import com.shopcentral.userservice.domain.AddressType;

import java.time.LocalDateTime;

public record AddressResponse(
        long id,
        AddressType addressType,
        String recipientName,
        String phoneE164,
        String addressLine1,
        String addressLine2,
        String locality,
        String administrativeArea,
        String postalCode,
        String countryCode,
        boolean defaultAddress,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {
}
