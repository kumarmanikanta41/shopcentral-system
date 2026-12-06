# ShopCentral Product Service

Spring Boot 4.2 / Java 25 service for the active product catalog and variant inventory. It uses JDBC against only `shopcentral_product_schema`, whose tables are provisioned by the existing database-migration module. This module does not run migrations or connect to a database as part of its tests.

## Local configuration

Run with Java 25 and Maven:

```powershell
$env:JWT_SECRET = "<at-least-32-random-UTF-8-bytes>"
$env:DB_URL = "jdbc:mysql://localhost:3306/shopcentral_product_schema?useSSL=false&allowPublicKeyRetrieval=true&connectionTimeZone=UTC"
$env:DB_USERNAME = "root"
$env:DB_PASSWORD = "<local-password>"
$env:OPENAPI_ENABLED = "true"
mvn spring-boot:run
```

The default server port is `8083`. Database connection settings can be overridden with `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD`; the default URL targets `localhost:3306/shopcentral_product_schema`. Supply passwords and JWT signing secrets only through the process environment or a secret manager. The service refuses to create its JWT decoder when `JWT_SECRET` is absent or shorter than 32 bytes. OpenAPI is disabled by default and can be enabled locally with `OPENAPI_ENABLED=true`.

Bearer tokens must be HS256-signed, have `iss=shopcentral-auth`, and contain `sub`, `roles`, and `permissions` claims. Role claims are mapped to `ROLE_*` authorities; mutation authorization is based on explicit permissions, never roles alone.

## API

All successful responses use `{ "data": ..., "timestamp": "...", "requestId": "..." }`. Errors use `{ "error": { "code": "...", "message": "...", "details": {} }, "timestamp": "...", "requestId": "..." }`. `X-Request-Id` is accepted when it contains 1–100 safe characters; otherwise the service creates one.

| Method and path | Access | Purpose |
|---|---|---|
| `GET /api/v1/products` | Public | Active catalog with `page` (0-based), `size` (1–100), `q`, `categoryId`, `minPriceMinor`, `maxPriceMinor`, `available`, `tag`, `sort`, `direction` |
| `GET /api/v1/products/{id}` | Public | Active product detail, categories, variants and current stock counts |
| `GET /api/v1/products/variants/{variantId}` | Public | Active product/variant price and current active/available state for checkout |
| `POST /api/v1/products` | `catalog.manage` | Create a draft with categories and priced variants |
| `PUT /api/v1/products/{id}` | `catalog.manage` | Update product, categories and variant details |
| `PATCH /api/v1/products/{id}/activation` | `catalog.manage` | Activate or deactivate a product |
| `GET /api/v1/inventory/variants/{variantId}` | `inventory.read` | Read on-hand, reserved and available quantities |
| `PATCH /api/v1/inventory/variants/{variantId}` | `inventory.adjust` | Apply a non-zero on-hand delta and optionally update low-stock threshold |
| `POST /api/v1/inventory/reservations` | `inventory.reserve` | Idempotently reserve a variant for an order until `expiresAt` |
| `POST /api/v1/inventory/reservations/{reservationId}/release` | `inventory.reserve` | Idempotently release an active reservation |

Prices are integer minor units (`BIGINT`), never decimal amounts. Catalog sorting is whitelisted (`name`, `price`, `createdAt`, `id`) and uses a stable ID tie-breaker. Inventory changes use row locks and are rejected if they would make on-hand stock lower than reserved stock. Reservation creation/release updates `inventory` and `inventory_reservations` transactionally.

Cart ownership and `GET /api/v1/cart` belong to the separate cart-service. That service scopes cart reads and writes to the authenticated JWT subject and returns only `cartId`, `currencyCode`, and `{variantId, quantity}` items—not client-supplied owner or prices. Order-service reads authoritative variant pricing/availability here and uses the internal inventory endpoints for reservation, commit, and release.

## Operational endpoints

- Health: `/actuator/health`
- Liveness/readiness: `/actuator/health/liveness`, `/actuator/health/readiness`
- OpenAPI JSON: `/v3/api-docs`
- Swagger UI: only through the authenticated, on-demand Swagger Service at `http://localhost:8090/swagger-ui/index.html`; keep this service's OpenAPI JSON private.

Health and OpenAPI endpoints are public; all other unmapped routes are denied by default.
