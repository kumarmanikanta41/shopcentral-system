# ShopCentral Backend Final Test Report

**Run date:** 2026-12-06  
**Overall result:** Automated backend tests pass. Native-MySQL migrations and representative gateway flows were verified before Config Server clients were added. The Config Server's authenticated profile endpoint and the test suite pass, but application startup and end-to-end flows have not yet been rerun with the new remote configuration bootstrap.

## Environment and scope

- Windows local environment; native MySQL 8.0.37 at `localhost:3306`. Docker MySQL was stopped; it is not the database target.
- The database schemas are `shopcentral_auth_schema`, `shopcentral_user_schema`, `shopcentral_product_schema`, `shopcentral_cart_schema`, `shopcentral_order_schema`, and `shopcentral_payment_schema`.
- Before Config Server client wiring, the six API services and Gateway were started against native MySQL. Live browser-facing requests went through `http://localhost:8080`; internal service calls (for example order-to-product inventory reservation and payment-to-order status updates) are direct service-to-service calls by design.
- Config Server now runs on `localhost:8888` by default, serves the classpath `config-repo` with `dev`, `qa`, `uat`, and `prod` property sets, and requires authenticated clients. Its credentials and secret values are environment-provided. The current report does not claim that all clients have been started against this new Config Server wiring.
- Swagger/OpenAPI is available on individual service ports when enabled; the Gateway does not proxy or aggregate `/swagger-ui/**` or `/v3/api-docs/**`.
- The sample accounts and payment provider are local test fixtures only. No live payment provider or production credentials were used.
- Direct `http://localhost:8081` through `http://localhost:8086` Swagger UI (`/swagger-ui/index.html`) and OpenAPI (`/v3/api-docs`) endpoints each returned `200`. The Gateway's `/swagger-ui/index.html` returned `404`, confirming it does not proxy/aggregate service documentation.

## Automated test suite

Command:

```powershell
mvn -B --no-transfer-progress -f backend\pom.xml test
```

| Result | Count |
|---|---:|
| Passed | 70 |
| Failed | 0 |
| Errors | 0 |
| Skipped | 0 |
| Maven reactor modules | 12 successful (11 modules plus parent aggregator) |

Command: `mvn -B --no-transfer-progress -f backend\pom.xml test`. Tests ran across sample-data, Config Server, API Gateway, auth, cart, order, payment, product, user, notification, and migration modules. The Config Server test verifies authentication and profile-specific configuration responses. Service tests primarily use unit/MockMvc-style tests and mocked dependencies/H2; they are not all real-MySQL, inter-service end-to-end tests. The Gateway test validates route IDs, destinations, and path predicates; that test alone does not prove upstream forwarding.

## Database migrations and fixtures

Flyway validated successfully against all six schemas on native MySQL; the schemas were already at the current migration version. The local sample-data loader detected pre-existing checkout data and stopped without modifying rows. The database had 10,000 products and existing auth, profile, address, cart, order, and payment records, but the prior records are not a clean, isolated fixture set. Exact fixture totals are therefore intentionally not claimed. A new empty-database seed run remains to be verified.

## Live API scenarios through the Gateway

| Scenario | Request/test data | Observed result |
|---|---|---|
| Health | `GET /actuator/health` on Gateway and service ports 8081–8086 | All returned `UP` in the pre-Config-Server native-MySQL run. |
| Customer login/identity | `POST /api/v1/auth/login` with `sample.user-02@example.test`; then `GET /api/v1/auth/me` with the returned access token | Login succeeded for user `8000002` with `ROLE_USER`; identity read succeeded. |
| Own profile/addresses | `GET /api/v1/users/me`; `GET /api/v1/users/me/addresses` using the customer token | Profile and own-address reads succeeded. |
| Catalog/cart | `GET /api/v1/products`; `GET /api/v1/cart` using the customer token | Catalog and cart reads succeeded. |
| Checkout | `POST /api/v1/orders` using the customer token and an idempotency key | Order `9300022` reached `CONFIRMED`. The exact key/body were not retained in the saved run notes. |
| Payment initiation | `POST /api/v1/payments` for order `9300022`, with an idempotency key | Payment `9700022` was created as `PENDING`. The exact key/body were not retained in the saved run notes. |
| Capture webhook | `POST /api/v1/webhooks/mock` with a valid signature and `payment.captured` event for payment `9700022` | Payment changed to `CAPTURED` and order to `PAID`. |
| Webhook replay/signature | Replayed the same signed capture event; then submitted an invalid signature | Replay returned `DUPLICATE`; invalid signature returned `401`. |
| Checkout idempotency | Replayed the original checkout request with its original idempotency key | The existing paid order was returned instead of creating a duplicate. |
| Order/payment reads | `GET /api/v1/orders/9300022`; `GET /api/v1/payments/9700022` | Customer reads succeeded and reflected `PAID` / `CAPTURED`. |
| Admin search/authorization | `GET /api/v1/admin/users` and `GET /api/v1/admin/orders` with an admin token; customer token attempted an admin route | Admin searches worked; customer request returned `403`. |
| Other paths | `GET /api/v1/users/me`, addresses, catalog, and finance refund initiation through the gateway | These representative operations succeeded; refund initiation does not verify approval or provider completion. |

These are pre-Config-Server live results. The sample account password is not repeated here; use only the local test fixture credential documented for the isolated development dataset. Test IDs are local database IDs and must not be hard-coded in a deployed client.

## Issues and limitations

1. The sample-data loader safely refuses to overwrite an existing conflicting/partial dataset. To verify exact fixture counts, use a separate empty local schema/database and run the seeder there.
2. The Config Server endpoint and profiles are covered by an automated integration test. A local runtime launch attempt did not leave an available listener on `localhost:8888`; Config Client startup with real environment-provided secrets and the full API flow remain unverified after the wiring change.
3. The refund request remained `PENDING`; refund approval/provider completion and order/payment reconciliation were not exercised.
4. Registration, refresh-token rotation/logout, profile/address mutation, product/inventory administration, account deactivation/role assignment, order cancellation/admin transitions, checkout concurrency, and notification delivery were not exercised live.
5. Gateway definitions and selected live paths were verified, not every operation. Swagger endpoints are direct developer interfaces and are not Gateway routes. Internal service-to-service calls do not traverse the public Gateway.
6. This is local-only verification; it is not a CI run, load/security audit, QA/UAT/production profile validation, or deployment approval.

## GitHub readiness

The files under `github-repo` are **not currently pushable from this directory**: it has no `.git` repository and no configured remote. No Git initialization or push was performed. After initializing/configuring the intended remote, review environment-specific secrets and local-only sample credentials before publishing.

## Frontend planning

Use the gateway as the client API base and consult [FRONTEND-FLOWS-AND-API-GUIDE.md](../architecture/FRONTEND-FLOWS-AND-API-GUIDE.md) for implemented customer/admin journeys, authorization boundaries, response caveats, and known gaps.
