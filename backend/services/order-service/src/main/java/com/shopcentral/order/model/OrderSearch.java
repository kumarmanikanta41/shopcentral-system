package com.shopcentral.order.model;

public record OrderSearch(
        OrderStatus status,
        Long userId,
        String orderNumber,
        int page,
        int size) {
}
