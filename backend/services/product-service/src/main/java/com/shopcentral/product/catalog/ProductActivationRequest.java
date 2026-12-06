package com.shopcentral.product.catalog;

import jakarta.validation.constraints.NotNull;

public record ProductActivationRequest(@NotNull Boolean active) {}
