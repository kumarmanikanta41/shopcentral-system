# ShopCentral Backend Testing Strategy

## Goals and current state

This document defines the evidence required before the backend is considered ready for frontend integration. It covers API exploration through OpenAPI/Swagger, database migrations, service behavior, cross-service flows, security, and deterministic local test data. Current execution evidence is in [FINAL-TEST-REPORT.md](FINAL-TEST-REPORT.md); the result there is partial, not a declaration that all APIs are production-ready.

The local backend has a Config Server, gateway, and six public API services. The Config Server is a required bootstrap dependency for normal service startup; tests use the isolated `test` profile and do not contact it. Notification is not a public gateway route.

## Local API and Swagger convention

Use one on-demand, authenticated Swagger Service for browser-based API exploration in `dev`, `qa`, `uat`, or `prod`. API services provide OpenAPI JSON privately to that aggregator, but their individual Swagger UIs are disabled. Keep service ports and `/v3/api-docs` endpoints on private networks; only the Swagger Service URL is made available to authorized testers.

| Service | Planned local URL | Swagger UI |
|---|---|---|
| Config Server (internal bootstrap) | `http://localhost:8888` | Not a Swagger endpoint |
| Swagger Service (on demand) | `http://localhost:8090` | `http://localhost:8090/swagger-ui/index.html` |
| API Gateway | `http://localhost:8080` | No Swagger routes |
| Auth, user, product/inventory, cart, order, payment | `http://localhost:8081`–`8086` | No individual UI; private OpenAPI JSON is aggregated by Swagger Service |
| Notification (internal) | `http://localhost:8087` | Not included; it is not a public Gateway API |

Browser API calls from “Try it out” use the environment's Gateway base URL; the Swagger aggregator rewrites each spec's server URL accordingly. The Swagger Service itself is not a Gateway route and must require Basic authentication plus private/VPN/TLS ingress controls. It is started only for authorized testing and stopped afterward. Swagger is not an authorization boundary: business endpoints still enforce authentication, permission, ownership, and validation. API service ports and raw OpenAPI JSON must not be exposed through public ingress.

## Test levels and required evidence

| Level | Scope | Required checks |
|---|---|---|
| Unit | Domain/service logic | State transitions, validations, monetary arithmetic, permission decisions, ownership, and error mapping |
| Web/API slice | Controller and security configuration | Request/response shapes, status codes, validation errors, authentication, authorization, pagination, and OpenAPI generation |
| Repository | SQL mappings and constraints | Database-specific queries, unique/check/FK behavior, transaction boundaries, and optimistic/locking behavior |
| Migration integration | Each Flyway schema | Apply from an empty MySQL database, validate checksums, rerun safely, and verify expected tables/indexes/constraints |
| Service integration | One service plus its owned MySQL schema | Real repository/service/API behavior using disposable MySQL, not an in-memory database substitute |
| Contract | Service REST/event boundaries | Producer OpenAPI/event schema compatibility and consumer behavior for valid, invalid, duplicate, and unknown-version messages |
| End-to-end | Registration through checkout/refund | Registration/login, catalog, cart, checkout, payment outcome, order history, cancellation/refund policy, and failure compensation |
| Security | All public and privileged routes | Default-deny, IDOR/BOLA, role/permission, inactive-role rejection, token/session revocation, mass assignment, webhook verification, and separation of duties |
| Performance/data scale | Catalog and common queries | 10,000-product fixture, pagination/filter plans, query latency, connection pool behavior, and no unbounded result sets |

All integration/e2e tests use disposable local or CI databases. Tests must clean up through isolated database/container teardown, not by running Flyway `clean` against a developer or shared database.

## Test-data contract

The development fixture must be deterministic, repeatable, and unavailable in QA/UAT/production startup paths. It must not be a Flyway production migration.

- Three test accounts per role present in the role catalogue (currently ten roles including `ROLE_USER`, `ROLE_ADMIN`, and the specialist staff roles).
- Account credentials are test-only, supplied or documented for the local profile, and never shared with deployed environments. Store passwords using the same adaptive password encoder as the auth service; never insert plaintext passwords.
- 10,000 synthetic products with unique slugs/SKUs, assigned brands/categories/tags, variants, images, and inventory. Use deterministic names and prices so API assertions are stable.
- Cart data for a representative subset of users, including empty, active, and multi-item carts.
- Orders in representative lifecycle states with immutable item/address snapshots and matching status history.
- Payment transactions, successful/failed/pending test outcomes, provider webhook fixtures, and refunds that respect approval and idempotency rules. No live provider credentials or real payment data.
- User profiles and addresses for customer accounts. Non-human service identities and external provider credentials are not seeded as human roles.

The seeder must report inserted row counts and fail if required counts or relationships are incorrect. It should support an explicit reset only against the isolated local test database.

## Local verification workflow

1. Start native MySQL on `localhost:3306` and the Config Server on `localhost:8888`. Supply Config Server credentials and all DB/JWT/internal-token/webhook secrets through local environment variables; never commit them.
2. Run the migration runner using the `dev` profile and verify Flyway success for each schema.
3. Start the gateway and required APIs with the `dev` profile and verify service health. Each service loads its properties from Config Server; do not put DB credentials or JWT secrets in service-local files.
4. Start the Swagger Service with the selected environment profile, set its Basic-auth credentials and browser-reachable Gateway URL, then use its single Swagger UI URL. Stop it after testing.
5. Load the sample dataset and assert exact fixture counts (three users for each of ten roles, 30 accounts total, 10,000 products, and related rows).
6. Run unit, integration, contract, security, and end-to-end suites; export reports and preserve relevant service logs.
7. Repeat migrations against an empty database and a database already at the previous migration version.

The current commands, sample identities, observed API responses, and unverified flows are recorded in [FINAL-TEST-REPORT.md](FINAL-TEST-REPORT.md). The latest full Maven test run passed 73 tests across 13 reactor modules. This does not substitute for the post-Config-Server live workflow verification still listed as a gap in that report.

Do not mark a service complete solely because it compiles or its Swagger page loads. Require its automated tests, migration checks, auth-negative tests, and at least one representative end-to-end flow.

## Backend completion gates

- Every requirement assigned to a service maps to an implemented API/event and an automated test.
- Every HTTP operation is described by OpenAPI and exposes consistent validation/error responses.
- Every protected operation has positive and negative authorization tests, including cross-user resource IDs.
- Migrations apply and validate on the selected MySQL version from both empty and upgrade states.
- The test fixture is reproducible and count-verified; no test-only data enters deployed profiles.
- Checkout, payment callbacks, retries, duplicate requests, and compensating actions are idempotent and tested.
- All service health checks, logs, and test reports provide enough information to diagnose failures without leaking secrets or PII.

