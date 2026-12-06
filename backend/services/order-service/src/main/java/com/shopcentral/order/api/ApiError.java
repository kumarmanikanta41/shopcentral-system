package com.shopcentral.order.api;

import java.time.Instant;
import java.util.Map;

public record ApiError(String code, String message, Map<String, String> details, Instant timestamp, String requestId) {
    public static ApiError of(String code, String message, Map<String, String> details, String requestId) {
        return new ApiError(code, message, details, Instant.now(), requestId);
    }
}
