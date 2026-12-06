package com.shopcentral.cart.api;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record CartQuantityRequest(
        @NotNull @Positive @Max(99) Integer quantity
) {
}
