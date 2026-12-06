package com.shopcentral.order.model;

public record PaymentContext(long ownerId, long amountMinor, String currencyCode, boolean payable) {
}
