package com.shopcentral.payment.api;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public final class PaymentRequests {
    private PaymentRequests() {
    }

    public record Initiate(@NotNull @Positive Long orderId) {
    }

    public record Refund(
            @NotNull @Positive Long amountMinor,
            @Size(max = 500) String reason) {
    }

    public record MockWebhook(
            @NotNull @Size(min = 1, max = 160) String eventId,
            @NotNull @Size(min = 1, max = 100) String eventType,
            @NotNull @Size(min = 1, max = 128) String providerTransactionId,
            @NotNull @PositiveOrZero Long amountMinor,
            @NotNull @Size(min = 3, max = 3) String currencyCode) {
    }
}
