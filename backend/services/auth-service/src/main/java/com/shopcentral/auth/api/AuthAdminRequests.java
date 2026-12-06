package com.shopcentral.auth.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;

public final class AuthAdminRequests {
    private AuthAdminRequests() {
    }

    public record AccountStatusUpdate(
            @NotBlank @Pattern(regexp = "ACTIVE|DISABLED") String status,
            @NotBlank @Size(max = 500) String reason) {
    }

    public record RoleGrant(
            @NotBlank @Pattern(regexp = "ROLE_[A-Z0-9_]{1,35}") String roleCode,
            Instant expiresAt,
            @NotBlank @Size(max = 500) String reason) {
    }
}
