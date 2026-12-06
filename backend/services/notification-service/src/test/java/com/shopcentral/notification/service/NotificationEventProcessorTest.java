package com.shopcentral.notification.service;

import com.shopcentral.notification.delivery.DeliveryRequest;
import com.shopcentral.notification.delivery.NotificationDeliveryAdapter;
import com.shopcentral.notification.idempotency.EventIdempotencyStore;
import com.shopcentral.notification.idempotency.InMemoryEventIdempotencyStore;
import com.shopcentral.notification.config.NotificationProperties;
import jakarta.validation.Validation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.JsonNode;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

class NotificationEventProcessorTest {
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final List<DeliveryRequest> delivered = new ArrayList<>();
    private NotificationEventProcessor processor;
    private boolean failNextDelivery;

    @BeforeEach
    void setUp() {
        NotificationProperties properties = new NotificationProperties(
                "auth", "orders", "test", 3, Duration.ofSeconds(1),
                Duration.ofDays(30), 100
        );
        EventIdempotencyStore idempotencyStore =
                new InMemoryEventIdempotencyStore(properties, Clock.systemUTC());
        NotificationDeliveryAdapter adapter = request -> {
            if (failNextDelivery) {
                failNextDelivery = false;
                throw new IllegalStateException("provider error containing private details");
            }
            delivered.add(request);
        };
        processor = new NotificationEventProcessor(
                objectMapper,
                Validation.buildDefaultValidatorFactory().getValidator(),
                idempotencyStore,
                adapter
        );
    }

    @Test
    void duplicateOrderConfirmationIsDeliveredOnce() throws Exception {
        String event = event("event-1", "OrderStatusChanged",
                "{\"channel\":\"EMAIL\",\"recipient\":\"person@example.test\","
                        + "\"orderNumber\":\"SC-101\",\"newStatus\":\"CONFIRMED\"}");

        processor.process(event);
        processor.process(event);

        assertEquals(1, delivered.size());
        assertEquals("Your ShopCentral order SC-101 is confirmed.", delivered.getFirst().body());
    }

    @Test
    void retryAfterProviderFailureCanDeliverAndDoesNotExposeProviderError() throws Exception {
        String event = event("event-2", "PasswordResetRequested",
                "{\"channel\":\"EMAIL\",\"recipient\":\"person@example.test\","
                        + "\"resetUrl\":\"https://shopcentral.example/reset?token=test-value\"}");
        failNextDelivery = true;

        NotificationProcessingException failure = assertThrows(
                NotificationProcessingException.class,
                () -> processor.process(event)
        );
        assertFalse(failure.getMessage().contains("private details"));
        processor.process(event);

        assertEquals(1, delivered.size());
        assertEquals("event-2", delivered.getFirst().idempotencyKey());
    }

    @Test
    void accountRegistrationAndCancellationEventsUseTheirVersionedContracts() throws Exception {
        processor.process(event("event-4", "AccountRegistered",
                "{\"channel\":\"EMAIL\",\"recipient\":\"person@example.test\","
                        + "\"verificationUrl\":\"https://shopcentral.example/verify?token=sample\"}"));
        processor.process(event("event-5", "OrderCancelled",
                "{\"channel\":\"SMS\",\"recipient\":\"+15555550123\",\"orderNumber\":\"SC-101\"}"));

        assertEquals(2, delivered.size());
        assertEquals("Verify your ShopCentral account: https://shopcentral.example/verify?token=sample",
                delivered.get(0).body());
        assertEquals("Your ShopCentral order SC-101 has been cancelled.", delivered.get(1).body());
    }

    @Test
    void nonConfirmationStatusDoesNotSendAnOrderConfirmation() throws Exception {
        processor.process(event("event-6", "OrderStatusChanged",
                "{\"channel\":\"EMAIL\",\"recipient\":\"person@example.test\","
                        + "\"orderNumber\":\"SC-101\",\"newStatus\":\"PENDING\"}"));

        assertEquals(0, delivered.size());
    }

    @Test
    void unsupportedSchemaIsRejectedWithoutDelivery() throws Exception {
        String event = objectMapper.writeValueAsString(new Event(
                "event-3", "OrderStatusChanged", 2, "order-1",
                "2026-12-05T00:00:00Z", "request-1",
                objectMapper.readTree("{\"channel\":\"EMAIL\",\"recipient\":\"person@example.test\","
                        + "\"orderNumber\":\"SC-101\",\"newStatus\":\"CONFIRMED\"}")
        ));

        assertThrows(InvalidNotificationEventException.class, () -> processor.process(event));
        assertEquals(0, delivered.size());
    }

    private String event(String id, String type, String data) throws Exception {
        return objectMapper.writeValueAsString(new Event(
                id, type, 1, "aggregate-1", "2026-12-05T00:00:00Z", "request-1",
                objectMapper.readTree(data)
        ));
    }

    private record Event(
            String eventId,
            String eventType,
            int schemaVersion,
            String aggregateId,
            String occurredAt,
            String correlationId,
            JsonNode data
    ) {
    }
}
