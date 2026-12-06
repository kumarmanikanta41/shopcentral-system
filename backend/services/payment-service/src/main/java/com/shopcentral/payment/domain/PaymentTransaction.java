package com.shopcentral.payment.domain;

import java.time.Instant;

public record PaymentTransaction(
        long id,
        long orderId,
        String providerCode,
        String providerTransactionId,
        String idempotencyKey,
        long amountMinor,
        String currencyCode,
        String status,
        String failureCode,
        Instant createdAt,
        Instant updatedAt) {
}
