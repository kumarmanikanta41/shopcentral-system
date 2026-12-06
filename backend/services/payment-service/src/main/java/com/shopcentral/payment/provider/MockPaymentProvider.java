package com.shopcentral.payment.provider;

import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class MockPaymentProvider implements PaymentProvider {
    @Override
    public String code() {
        return "MOCK";
    }

    @Override
    public String createTransactionReference() {
        return "mock_" + UUID.randomUUID();
    }
}
