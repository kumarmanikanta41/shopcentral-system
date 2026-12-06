package com.shopcentral.product.api;

import java.time.Instant;
import java.util.Map;

public record ApiError(ErrorBody error, Instant timestamp, String requestId) {
    public static ApiError of(String code, String message, Map<String, String> details, String requestId) {
        return new ApiError(new ErrorBody(code, message, details), Instant.now(), requestId);
    }

    public record ErrorBody(String code, String message, Map<String, String> details) {}
}
