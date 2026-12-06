package com.shopcentral.cart.api;

import java.time.Instant;
import java.util.Map;

public record ApiErrorResponse(boolean success, ErrorBody error, Instant timestamp, String requestId) {
    public static ApiErrorResponse of(String code, String message, Map<String, String> fieldErrors, String requestId) {
        return new ApiErrorResponse(false, new ErrorBody(code, message, fieldErrors), Instant.now(), requestId);
    }

    public record ErrorBody(String code, String message, Map<String, String> fieldErrors) {
    }
}
