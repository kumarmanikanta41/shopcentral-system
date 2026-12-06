package com.shopcentral.product.api;

import java.time.Instant;

public record ApiEnvelope<T>(T data, Instant timestamp, String requestId) {
    public static <T> ApiEnvelope<T> of(T data, String requestId) {
        return new ApiEnvelope<>(data, Instant.now(), requestId);
    }
}
