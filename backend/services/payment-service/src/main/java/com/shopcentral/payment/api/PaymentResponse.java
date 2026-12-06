package com.shopcentral.payment.api;

import java.time.Instant;

import com.shopcentral.payment.domain.PaymentTransaction;
import com.shopcentral.payment.domain.RefundRequest;

public final class PaymentResponse {
    private PaymentResponse() {
    }

    public record Payment(
            long id,
            long orderId,
            String providerCode,
            String providerReference,
            long amountMinor,
            String currencyCode,
            String status,
            Instant createdAt,
            Instant updatedAt) {
        public static Payment from(PaymentTransaction transaction) {
            return new Payment(transaction.id(), transaction.orderId(), transaction.providerCode(),
                    redact(transaction.providerTransactionId()), transaction.amountMinor(), transaction.currencyCode(),
                    transaction.status(), transaction.createdAt(), transaction.updatedAt());
        }
    }

    public record Refund(
            long id,
            long paymentTransactionId,
            long amountMinor,
            String status,
            String reason,
            Instant processedAt,
            Instant createdAt) {
        public static Refund from(RefundRequest refund) {
            return new Refund(refund.id(), refund.paymentTransactionId(), refund.amountMinor(),
                    refund.status(), refund.reason(), refund.processedAt(), refund.createdAt());
        }
    }

    private static String redact(String reference) {
        if (reference == null || reference.isBlank()) {
            return null;
        }
        String suffix = reference.substring(Math.max(0, reference.length() - 6));
        return "••••" + suffix;
    }
}
