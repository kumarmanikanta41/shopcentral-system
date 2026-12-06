package com.shopcentral.notification.event;

import tools.jackson.databind.JsonNode;

public record NotificationEventV1(
        String eventId,
        String eventType,
        int schemaVersion,
        String aggregateId,
        String occurredAt,
        String correlationId,
        JsonNode data
) {
}
