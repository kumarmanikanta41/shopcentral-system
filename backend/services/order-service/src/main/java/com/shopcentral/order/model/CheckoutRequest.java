package com.shopcentral.order.model;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record CheckoutRequest(@NotNull @Positive Long shippingAddressId) {
}
