package com.shopcentral.product.catalog;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public record ProductVariantRequest(
        Long id,
        @NotBlank @Size(max = 64) String sku,
        @NotNull @PositiveOrZero Long unitPriceMinor,
        @NotBlank @Pattern(regexp = "^[A-Z]{3}$") String currencyCode
) {}
