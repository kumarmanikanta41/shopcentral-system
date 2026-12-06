package com.shopcentral.notification.delivery;

public class NotificationDeliveryException extends RuntimeException {
    public NotificationDeliveryException() {
        super("Notification delivery failed");
    }
}
