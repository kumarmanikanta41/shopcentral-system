package com.shopcentral.notification.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "shopcentral.notification")
public record NotificationProperties(
        String authTopic,
        String orderTopic,
        String consumerGroup,
        int maxRetries,
        Duration retryInterval,
        Duration idempotencyRetention,
        int idempotencyCapacity
) {
}
