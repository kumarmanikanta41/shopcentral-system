package com.shopcentral.notification.idempotency;

public interface EventIdempotencyStore {
    ClaimResult claim(String eventId);

    void markCompleted(String eventId);

    void release(String eventId);

    enum ClaimResult {
        CLAIMED,
        ALREADY_COMPLETED,
        IN_PROGRESS
    }
}
