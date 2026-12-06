package com.shopcentral.notification.service;

import com.shopcentral.notification.delivery.DeliveryRequest;
import com.shopcentral.notification.delivery.NotificationDeliveryAdapter;
import com.shopcentral.notification.event.AccountRegisteredV1;
import com.shopcentral.notification.event.NotificationChannel;
import com.shopcentral.notification.event.NotificationEventV1;
import com.shopcentral.notification.event.OrderCancelledV1;
import com.shopcentral.notification.event.OrderStatusChangedV1;
import com.shopcentral.notification.event.PasswordResetRequestedV1;
import com.shopcentral.notification.idempotency.EventIdempotencyStore;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.JsonNode;

import java.net.URI;
import java.util.Optional;
import java.util.Set;

@Service
public class NotificationEventProcessor {
    private final ObjectMapper objectMapper;
    private final Validator validator;
    private final EventIdempotencyStore idempotencyStore;
    private final NotificationDeliveryAdapter deliveryAdapter;

    public NotificationEventProcessor(
            ObjectMapper objectMapper,
            Validator validator,
            EventIdempotencyStore idempotencyStore,
            NotificationDeliveryAdapter deliveryAdapter
    ) {
        this.objectMapper = objectMapper;
        this.validator = validator;
        this.idempotencyStore = idempotencyStore;
        this.deliveryAdapter = deliveryAdapter;
    }

    public void process(String json) {
        NotificationEventV1 event = parseEnvelope(json);
        if (event.eventId() == null || event.eventId().isBlank()
                || event.eventType() == null || event.eventType().isBlank()
                || event.schemaVersion() != 1 || event.aggregateId() == null
                || event.aggregateId().isBlank() || event.occurredAt() == null
                || event.correlationId() == null || event.correlationId().isBlank()
                || event.data() == null) {
            throw new InvalidNotificationEventException();
        }
        try {
            java.time.Instant.parse(event.occurredAt());
        } catch (java.time.DateTimeException exception) {
            throw new InvalidNotificationEventException();
        }
        EventIdempotencyStore.ClaimResult claim;
        try {
            claim = idempotencyStore.claim(event.eventId());
        } catch (RuntimeException exception) {
            throw new NotificationProcessingException();
        }
        if (claim == EventIdempotencyStore.ClaimResult.ALREADY_COMPLETED) {
            return;
        }
        if (claim == EventIdempotencyStore.ClaimResult.IN_PROGRESS) {
            throw new NotificationProcessingException();
        }

        try {
            render(event).ifPresent(deliveryAdapter::deliver);
            idempotencyStore.markCompleted(event.eventId());
        } catch (InvalidNotificationEventException exception) {
            idempotencyStore.release(event.eventId());
            throw exception;
        } catch (RuntimeException exception) {
            idempotencyStore.release(event.eventId());
            throw new NotificationProcessingException();
        }
    }

    private NotificationEventV1 parseEnvelope(String json) {
        try {
            NotificationEventV1 event = objectMapper.readValue(json, NotificationEventV1.class);
            if (event == null) {
                throw new InvalidNotificationEventException();
            }
            return event;
        } catch (JacksonException exception) {
            throw new InvalidNotificationEventException();
        }
    }

    private Optional<DeliveryRequest> render(NotificationEventV1 event) {
        return switch (event.eventType()) {
            case "AccountRegistered" -> {
                AccountRegisteredV1 data = data(event, AccountRegisteredV1.class);
                validate(data);
                validateLink(data.verificationUrl());
                yield Optional.of(message(event.eventId(), data.channel(), data.recipient(),
                        "Verify your ShopCentral account",
                        "Verify your ShopCentral account: " + data.verificationUrl()));
            }
            case "PasswordResetRequested" -> {
                PasswordResetRequestedV1 data = data(event, PasswordResetRequestedV1.class);
                validate(data);
                validateLink(data.resetUrl());
                yield Optional.of(message(event.eventId(), data.channel(), data.recipient(),
                        "Reset your ShopCentral password",
                        "Reset your ShopCentral password: " + data.resetUrl()));
            }
            case "OrderStatusChanged" -> {
                OrderStatusChangedV1 data = data(event, OrderStatusChangedV1.class);
                validate(data);
                if ("CONFIRMED".equalsIgnoreCase(data.newStatus())) {
                    yield Optional.of(message(event.eventId(), data.channel(), data.recipient(),
                            "ShopCentral order confirmed",
                            "Your ShopCentral order " + data.orderNumber() + " is confirmed."));
                }
                yield Optional.empty();
            }
            case "OrderCancelled" -> {
                OrderCancelledV1 data = data(event, OrderCancelledV1.class);
                validate(data);
                yield Optional.of(message(event.eventId(), data.channel(), data.recipient(),
                        "ShopCentral order cancelled",
                        "Your ShopCentral order " + data.orderNumber() + " has been cancelled."));
            }
            default -> throw new InvalidNotificationEventException();
        };
    }

    private <T> T data(NotificationEventV1 event, Class<T> type) {
        try {
            return objectMapper.treeToValue(event.data(), type);
        } catch (JacksonException exception) {
            throw new InvalidNotificationEventException();
        }
    }

    private void validate(Object data) {
        Set<ConstraintViolation<Object>> violations = validator.validate(data);
        if (!violations.isEmpty()) {
            throw new InvalidNotificationEventException();
        }
    }

    private void validateLink(String value) {
        try {
            URI uri = URI.create(value);
            if (!("https".equalsIgnoreCase(uri.getScheme())
                    || "http".equalsIgnoreCase(uri.getScheme()))
                    || uri.getHost() == null) {
                throw new InvalidNotificationEventException();
            }
        } catch (IllegalArgumentException exception) {
            throw new InvalidNotificationEventException();
        }
    }

    private DeliveryRequest message(
            String eventId,
            NotificationChannel channel,
            String recipient,
            String subject,
            String body
    ) {
        return new DeliveryRequest(eventId, channel, recipient, subject, body);
    }
}
