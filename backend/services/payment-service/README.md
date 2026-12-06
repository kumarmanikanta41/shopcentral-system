# ShopCentral Payment Service

Spring Boot 4.2 / Java 25 service on port `8086`. It owns only the
`shopcentral_payment_schema` schema and uses its existing tables:
`payment_transactions`, `refunds`, and `provider_webhook_events`. It does not
run migrations, access other schemas, use Docker, or connect to a database as
part of its build or test suite.

## Local configuration

The service expects host MySQL to be provisioned already. Defaults are
`localhost:3306`, database `shopcentral_payment_schema`, and database username
`root`; override the URL and username with `DB_URL` and
`DB_USERNAME` when needed. A password is mandatory: provide `DB_PASSWORD` (or
`LOCAL_DB_PASSWORD`) through the process environment or an OS secret manager.
Set it interactively or inject it from a secret manager; do not put its value
in a command, terminal transcript, source file, or other repository file. The
runtime database account should have access only to `shopcentral_payment_schema`.

Set `JWT_SECRET` through the process environment. It must contain at least 32
UTF-8 bytes and is used only for HS256 JWT validation. Tokens must have issuer
`shopcentral-auth` and `sub`, `roles`, and `permissions` claims. Set
`PAYMENT_MOCK_WEBHOOK_SECRET` to a separate, local-only secret of at least 32
bytes to enable mock callbacks. No secret values belong in this repository.
`ORDER_SERVICE_URL` defaults to `http://localhost:8085`.

Run from this directory:

```powershell
mvn test
mvn spring-boot:run
```

The test and package lifecycle does not require DB credentials or a DB server.
Running the application uses the process environment and host MySQL; this
service does not start infrastructure.

## API

- `POST /api/v1/payments` — authenticated customer with `ROLE_USER` and
  `orders.read.own`; accepts only `orderId` and requires `Idempotency-Key`.
  The amount, currency, and payable state come from the order service, never
  the browser.
- `GET /api/v1/payments/{paymentId}` — an owner with `orders.read.own` or staff
  with `payments.read`. Customer ownership is checked by the order service;
  inaccessible resources are returned as not found. Provider references are
  redacted.
- `POST /api/v1/payments/{paymentId}/refunds` — requires both `ROLE_FINANCE`
  and `refunds.request`, and an idempotency key. It creates a bounded `PENDING`
  request only.
- `POST /api/v1/webhooks/mock` — anonymous transport, but accepts only a strict
  JSON event with an HMAC-SHA256 `X-Mock-Signature` over the exact request
  bytes. It deduplicates event IDs and permits only provider-driven state
  transitions. The mock secret is never returned by an endpoint.
- `GET /actuator/health`, `/actuator/health/liveness`, and
  `/actuator/health/readiness` — health endpoints.
- The Payment Service Swagger UI is disabled. Its OpenAPI JSON is consumed privately by
  the authenticated Swagger Service at `http://localhost:8090/swagger-ui/index.html`;
  do not publish the Payment Service port or `/v3/api-docs`.

The order service provides
`GET /internal/api/v1/orders/{orderId}/payment-context`, authenticated with the
forwarded bearer token, and returns trusted `ownerId`, `amountMinor`,
`currencyCode`, and `payable` fields. After a valid provider event, payment
status is sent to `POST /internal/api/v1/orders/{orderId}/payment-status` using
the shared `INTERNAL_SERVICE_TOKEN`; the order service then commits/releases
inventory and updates the order state. The payment service fails closed if
either dependency call is unavailable.

The local end-to-end checkout, signed capture, and fulfillment sequence is in
the [Local Flow Testing Guide](../../../docs/testing/LOCAL-FLOW-TESTING-GUIDE.md).

Only the mock adapter is implemented; there are no live provider clients,
credentials, card/account fields, or real payment data. The payment migration
does not persist refund requester/approver identities, and does not provide
approval audit data. Therefore there is deliberately no refund approval
endpoint or approval transition; a pending refund request is not a completed
refund. Do not enable approval until the schema and separation-of-duties policy
can durably record and verify distinct requester and approver identities.

## Response conventions

Business API success and error responses use the requirements envelope with
`success`, `data` or `error`, `timestamp`, and `requestId`. Validation errors
return field-level errors; unexpected errors do not expose stack traces or
database/provider details.
