package com.shopcentral.payment.integration;

import org.springframework.security.core.Authentication;

public interface OrderServiceClient {
    PaymentContext paymentContext(long orderId, Authentication authentication);

    void updatePaymentStatus(long orderId, String status);

    record PaymentContext(long ownerId, long amountMinor, String currencyCode, boolean payable) {
    }
}
