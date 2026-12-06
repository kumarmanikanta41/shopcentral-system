package com.shopcentral.payment.api;

import java.time.Instant;
import java.util.UUID;

public record ApiEnvelope<T>(boolean success, T data, Instant timestamp, String requestId) {
    public static <T> ApiEnvelope<T> success(T data, String requestId) {
        return new ApiEnvelope<>(true, data, Instant.now(), requestId(requestId));
    }

    public static String requestId(String requestId) {
        return requestId == null || !requestId.matches("[A-Za-z0-9._:-]{1,128}")
                ? UUID.randomUUID().toString() : requestId;
    }
}
