package com.shopcentral.order.service;

import com.shopcentral.order.model.OrderDetail;

public record CheckoutResult(OrderDetail order, boolean replayed) {
}
