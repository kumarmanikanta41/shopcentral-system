package com.shopcentral.notification.delivery;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Component
@Profile("local")
public class MockNotificationDeliveryAdapter implements NotificationDeliveryAdapter {
    private final Set<String> deliveredKeys = ConcurrentHashMap.newKeySet();

    @Override
    public void deliver(DeliveryRequest request) {
        deliveredKeys.add(request.idempotencyKey());
    }

    public int deliveredCount() {
        return deliveredKeys.size();
    }
}
