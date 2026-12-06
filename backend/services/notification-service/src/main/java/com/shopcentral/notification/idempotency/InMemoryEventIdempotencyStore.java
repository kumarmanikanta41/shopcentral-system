package com.shopcentral.notification.idempotency;

import com.shopcentral.notification.config.NotificationProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

@Component
@Profile("local")
public class InMemoryEventIdempotencyStore implements EventIdempotencyStore {
    private final Map<String, Entry> entries = new HashMap<>();
    private final long retentionMillis;
    private final int capacity;
    private final Clock clock;

    @Autowired
    public InMemoryEventIdempotencyStore(NotificationProperties properties) {
        this(properties, Clock.systemUTC());
    }

    public InMemoryEventIdempotencyStore(NotificationProperties properties, Clock clock) {
        this.retentionMillis = properties.idempotencyRetention().toMillis();
        this.capacity = properties.idempotencyCapacity();
        this.clock = clock;
    }

    @Override
    public synchronized ClaimResult claim(String eventId) {
        pruneExpired();
        Entry entry = entries.get(eventId);
        if (entry != null) {
            return entry.completed ? ClaimResult.ALREADY_COMPLETED : ClaimResult.IN_PROGRESS;
        }
        if (entries.size() >= capacity) {
            throw new IllegalStateException("Idempotency capacity exhausted");
        }
        entries.put(eventId, new Entry(false, clock.instant()));
        return ClaimResult.CLAIMED;
    }

    @Override
    public synchronized void markCompleted(String eventId) {
        entries.put(eventId, new Entry(true, clock.instant()));
    }

    @Override
    public synchronized void release(String eventId) {
        Entry entry = entries.get(eventId);
        if (entry != null && !entry.completed) {
            entries.remove(eventId);
        }
    }

    private void pruneExpired() {
        Instant expiry = clock.instant().minusMillis(retentionMillis);
        entries.entrySet().removeIf(entry -> entry.getValue().completed
                && entry.getValue().updatedAt.isBefore(expiry));
    }

    private record Entry(boolean completed, Instant updatedAt) {
    }
}
