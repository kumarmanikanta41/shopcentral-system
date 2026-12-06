package com.shopcentral.notification.api;

import com.shopcentral.notification.delivery.DeliveryRequest;
import com.shopcentral.notification.delivery.NotificationDeliveryAdapter;
import com.shopcentral.notification.event.NotificationChannel;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@Profile("local")
@Tag(name = "Internal notification test")
public class NotificationTestController {
    private final NotificationDeliveryAdapter deliveryAdapter;

    public NotificationTestController(NotificationDeliveryAdapter deliveryAdapter) {
        this.deliveryAdapter = deliveryAdapter;
    }

    @PostMapping("/internal/test-notifications")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Send a fixed test message using the local mock adapter")
    public void sendTestNotification(@Valid @RequestBody TestNotificationRequest request) {
        deliveryAdapter.deliver(new DeliveryRequest(
                "local-test-" + UUID.randomUUID(),
                request.channel(),
                request.recipient(),
                "ShopCentral local notification test",
                "This is a test notification from the local mock adapter."
        ));
    }

    public record TestNotificationRequest(
            @NotNull NotificationChannel channel,
            @NotBlank @Size(max = 320) String recipient
    ) {
    }
}
