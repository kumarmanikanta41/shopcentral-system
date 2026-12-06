package com.shopcentral.payment.domain;

import java.time.Instant;

public record RefundRequest(
        long id,
        long paymentTransactionId,
        String providerRefundId,
        String idempotencyKey,
        long amountMinor,
        String status,
        String reason,
        Instant processedAt,
        Instant createdAt) {
}
