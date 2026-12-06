package com.shopcentral.payment.provider;

public interface PaymentProvider {
    String code();

    String createTransactionReference();
}
