package com.shopcentral.payment.api;

import java.time.Instant;
import java.util.Map;

public record ApiErrorEnvelope(
        boolean success,
        ErrorBody error,
        Instant timestamp,
        String requestId) {
    public record ErrorBody(String code, String message, Map<String, String> fieldErrors) {
    }
}
