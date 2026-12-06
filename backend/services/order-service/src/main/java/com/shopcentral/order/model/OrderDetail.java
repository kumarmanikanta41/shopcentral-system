package com.shopcentral.order.model;

import java.util.List;

public record OrderDetail(
        OrderSummary order,
        AddressSnapshot shippingAddress,
        List<OrderItemSnapshot> items,
        List<StatusHistoryEntry> history) {
}
