package com.shopcentral.auth.api;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class AuthRequests {

    private AuthRequests() {
    }

    public record Credentials(
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(min = 12, max = 72) String password) {
    }

    public record Refresh(@NotBlank @Size(max = 128) String refreshToken) {
    }

    public record Logout(@NotBlank @Size(max = 128) String refreshToken) {
    }
}
