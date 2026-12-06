package com.shopcentral.notification.event;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record AccountRegisteredV1(
        @NotNull NotificationChannel channel,
        @NotBlank @Size(max = 320) String recipient,
        @NotBlank @Size(max = 2048) String verificationUrl
) {
}
