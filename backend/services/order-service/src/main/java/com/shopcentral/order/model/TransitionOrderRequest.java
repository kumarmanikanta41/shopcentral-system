package com.shopcentral.order.model;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record TransitionOrderRequest(@NotNull OrderStatus status, @Size(max = 500) String reason) {
}
