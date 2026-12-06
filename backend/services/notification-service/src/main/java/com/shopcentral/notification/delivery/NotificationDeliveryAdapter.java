package com.shopcentral.notification.delivery;

public interface NotificationDeliveryAdapter {
    void deliver(DeliveryRequest request) throws NotificationDeliveryException;
}
