package com.shopcentral.order.store;

import java.util.Optional;

import com.shopcentral.order.model.CheckoutCommand;
import com.shopcentral.order.model.CheckoutRecord;
import com.shopcentral.order.model.OrderDetail;
import com.shopcentral.order.model.OrderPage;
import com.shopcentral.order.model.OrderSearch;
import com.shopcentral.order.model.OrderSummary;
import com.shopcentral.order.model.OrderStatus;

public interface OrderStore {
    Optional<CheckoutRecord> findCheckout(long userId, String idempotencyKey);

    long createOrder(CheckoutCommand command);

    OrderPage<OrderSummary> findOwnedOrders(long userId, int page, int size);

    Optional<OrderDetail> findOwnedOrder(long userId, long orderId);

    OrderPage<OrderSummary> searchOrders(OrderSearch search);

    Optional<OrderDetail> findOrder(long orderId);

    void transition(long orderId, Long ownerId, long actorUserId, OrderStatus target, String reason);
}
