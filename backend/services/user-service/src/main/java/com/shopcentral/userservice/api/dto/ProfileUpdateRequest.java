package com.shopcentral.userservice.api.dto;

import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record ProfileUpdateRequest(
        @Size(max = 100) String firstName,
        @Size(max = 100) String lastName,
        @Pattern(regexp = "^\\+[1-9][0-9]{1,14}$", message = "must be a valid E.164 phone number")
        String phoneE164,
        @Past(message = "must be a date in the past") LocalDate dateOfBirth) {
}
