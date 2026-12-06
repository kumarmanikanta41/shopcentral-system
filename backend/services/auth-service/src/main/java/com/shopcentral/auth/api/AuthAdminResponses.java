package com.shopcentral.auth.api;

import java.time.Instant;
import java.util.List;

public final class AuthAdminResponses {
    private AuthAdminResponses() {
    }

    public record User(
            long userId,
            String email,
            String accountStatus,
            Instant createdAt) {
    }

    public record UserPage(
            List<User> users,
            int page,
            int size,
            long totalElements) {
    }

    public record Role(
            String roleCode,
            String description,
            boolean assignable,
            Instant assignedAt,
            Instant expiresAt) {
    }
}
