package com.shopcentral.cart.api;

import java.time.Instant;

public record ApiResponse<T>(boolean success, T data, Instant timestamp, String requestId) {
    public static <T> ApiResponse<T> success(T data, String requestId) {
        return new ApiResponse<>(true, data, Instant.now(), requestId);
    }
}
