package com.shopcentral.notification.delivery;

import com.shopcentral.notification.event.NotificationChannel;

public record DeliveryRequest(
        String idempotencyKey,
        NotificationChannel channel,
        String recipient,
        String subject,
        String body
) {
}
