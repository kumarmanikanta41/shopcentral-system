package com.shopcentral.userservice.api.dto;

import com.shopcentral.userservice.domain.AddressType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record AddressRequest(
        @NotNull AddressType addressType,
        @NotBlank @Size(max = 200) String recipientName,
        @Pattern(regexp = "^\\+[1-9][0-9]{1,14}$", message = "must be a valid E.164 phone number")
        String phoneE164,
        @NotBlank @Size(max = 200) String addressLine1,
        @Size(max = 200) String addressLine2,
        @NotBlank @Size(max = 120) String locality,
        @Size(max = 120) String administrativeArea,
        @NotBlank @Size(max = 32) String postalCode,
        @NotBlank @Pattern(regexp = "^[A-Z]{2}$", message = "must be a two-letter uppercase ISO country code")
        String countryCode,
        boolean defaultAddress) {
}
