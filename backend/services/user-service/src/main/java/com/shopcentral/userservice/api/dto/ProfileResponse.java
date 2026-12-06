package com.shopcentral.userservice.api.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record ProfileResponse(
        long userId,
        String firstName,
        String lastName,
        String phoneE164,
        LocalDate dateOfBirth,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {
}
