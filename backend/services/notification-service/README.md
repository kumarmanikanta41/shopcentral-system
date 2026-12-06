# Notification Service

Internal, Kafka-driven Spring Boot service for account verification, password reset, order confirmation, and order cancellation notifications. It has no business database or database migrations.

## Local run

Requires Java 25, Maven, and Kafka available at `localhost:9092` (or set `KAFKA_BOOTSTRAP_SERVERS`). The default `local` profile uses an in-memory email/SMS adapter; no provider credentials are needed.

```powershell
mvn test
mvn spring-boot:run
```

The service listens on `127.0.0.1:8087`. Local internal endpoints:

- `GET http://localhost:8087/internal/health`
- `POST http://localhost:8087/internal/test-notifications` with `{"channel":"EMAIL","recipient":"developer@example.test"}` or `SMS`
- OpenAPI and Swagger UI are disabled. Notification is an internal event consumer and is not included in the public API Swagger aggregate.

The test endpoint sends only a fixed non-sensitive message and is enabled only with the local profile. Keep this service and its test endpoint on a private development network; it is not a public Gateway route.

## Kafka event contract

Consumers subscribe to `shopcentral.auth.events.v1` and `shopcentral.order.events.v1`. Each message is a JSON envelope with `eventId`, `eventType`, `schemaVersion`, `aggregateId`, `occurredAt`, `correlationId`, and a `data` object. Supported event types use schema version `1`:

| `eventType` | `data` |
|---|---|
| `AccountRegistered` | `channel`, `recipient`, `verificationUrl` |
| `PasswordResetRequested` | `channel`, `recipient`, `resetUrl` |
| `OrderStatusChanged` | `channel`, `recipient`, `orderNumber`, `newStatus` (`CONFIRMED` sends confirmation; other statuses are ignored) |
| `OrderCancelled` | `channel`, `recipient`, `orderNumber` |

`channel` is `EMAIL` or `SMS`. The auth producer creates single-use, expiring links; the notification service does not create, validate, or persist account tokens. Events with malformed data, unsupported event types, or unsupported schema versions go directly to the topic's `.DLT`; transient delivery/processing errors receive three bounded retries before dead-lettering. Provision source and `.DLT` topics with appropriate ACLs, retention, and capacity before deployment.

The in-memory idempotency ledger and mock adapter are local-development implementations. They deduplicate concurrent/replayed events while the process is running and are intentionally not a durable production ledger. A production delivery adapter must honor `eventId` as its provider idempotency key, and a production `EventIdempotencyStore` must be shared/durable before claiming restart-safe deduplication. No database or credentials are configured here. Failed events can be replayed from the DLT after the cause is corrected.

Logs contain Kafka location and failure type only; payloads, recipient addresses, event data, links, tokens, passwords, and provider error details are not logged.
