package com.shopcentral.auth.api;

import java.util.List;

public final class AuthResponses {

    private AuthResponses() {
    }

    public record Token(
            long userId,
            String email,
            String accessToken,
            String tokenType,
            long expiresIn,
            String refreshToken,
            List<String> roles,
            List<String> permissions) {
    }

    public record Me(
            long userId,
            String email,
            String accountStatus,
            List<String> roles,
            List<String> permissions) {
    }
}
