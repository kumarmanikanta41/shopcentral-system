package com.shopcentral.order.config;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import com.shopcentral.order.api.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

@Component
public class InternalServiceTokenVerifier {
    private final byte[] expectedToken;

    public InternalServiceTokenVerifier(
            @Value("${shopcentral.downstream.internal-service-token:}") String token) {
        this.expectedToken = token.getBytes(StandardCharsets.UTF_8);
    }

    public void requireValid(String suppliedToken) {
        if (expectedToken.length < 32) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "INTERNAL_AUTH_NOT_CONFIGURED",
                    "Internal service authentication is not configured");
        }
        byte[] supplied = suppliedToken == null ? new byte[0] : suppliedToken.getBytes(StandardCharsets.UTF_8);
        if (!MessageDigest.isEqual(expectedToken, supplied)) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INTERNAL_AUTH_REQUIRED",
                    "A valid internal service token is required");
        }
    }
}
