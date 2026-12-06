# ShopCentral System Design

## 1. Purpose and design basis

This document translates the [refined requirements](../requirements/shopcentral-requirements-refined.md) into a deployable service architecture. The platform is a responsive React storefront backed by independently deployable Spring services. Each service owns its schema and communicates through APIs or events; no service reads another service's tables.

> **Implementation status:** The gateway, six public API services, Config Server, and an on-demand Swagger Service are implemented. The Config Server uses a classpath-native repository with `dev`, `qa`, `uat`, and `prod` property sets and authenticated clients. The Swagger Service presents one authenticated UI and retrieves private OpenAPI JSON from the six public APIs. Automated tests cover aggregation/authentication, but live Config Client startup and environment deployment still require verification. Redis, Kafka, discovery, production provider integrations, and some event-driven flows remain design targets. For current technology gaps, see [TECH-STACK-GAPS-AND-OPTIONS.md](TECH-STACK-GAPS-AND-OPTIONS.md); for project-specific security verification gaps, see [SECURITY-GAP-ASSESSMENT.md](SECURITY-GAP-ASSESSMENT.md). For implemented routes and frontend behavior, use [FRONTEND-FLOWS-AND-API-GUIDE.md](FRONTEND-FLOWS-AND-API-GUIDE.md); for executed checks and gaps, use [FINAL-TEST-REPORT.md](../testing/FINAL-TEST-REPORT.md).

### Architectural decisions

1. The API Gateway is the only public backend entry point.
2. Synchronous REST is used when a response is required to complete the current user action. Kafka is used for domain events and background work.
3. MySQL schemas are service-owned. Cross-service IDs are logical references; no cross-schema foreign keys or shared-table access.
4. Redis is shared cache infrastructure, not a standalone application microservice. Domain services own their cache-aside logic, key namespaces, TTLs, invalidation, and cache metrics. Redis is not the sole durable source for business-critical data.
5. Order checkout is a Saga with idempotent steps and compensating actions; there is no distributed database transaction.
6. The migration runner is an operator-invoked deployment job, not an always-on API service. It runs before a service rollout and exits with a non-zero status on failure.
7. Versions below are the approved baselines in the requirements, not a promise that every product can be upgraded independently. Pin versions and validate the official compatibility matrix before a release.

## 2. Context and deployment view

```mermaid
flowchart LR
    Browser[React 19.3.1 + TypeScript 7 + Bootstrap 5.3.9] -->|HTTPS| Gateway[Spring Cloud Gateway]
    Operator[Authorized tester] -->|On demand; VPN or private TLS ingress| Swagger[Swagger Service]
    Swagger -. private OpenAPI JSON .-> Auth
    Swagger -. private OpenAPI JSON .-> User
    Swagger -. private OpenAPI JSON .-> Product
    Swagger -. private OpenAPI JSON .-> Cart
    Swagger -. private OpenAPI JSON .-> Order
    Swagger -. private OpenAPI JSON .-> Payment
    Swagger -. Try it out through environment Gateway URL .-> Gateway
    Gateway --> Auth[Auth Service]
    Gateway --> User[User Service]
    Gateway --> Product[Product Service]
    Gateway --> Cart[Cart Service]
    Gateway --> Order[Order Service]
    Gateway --> Payment[Payment Service]
    Auth --> AuthDB[(auth_schema)]
    User --> UserDB[(user_schema)]
    Product --> ProductDB[(product_schema)]
    Cart --> CartDB[(cart_schema)]
    Cart -->|cart state; cart-scoped ACL/keyspace| Redis[(Shared Redis Platform 8.12.1)]
    Product -->|catalog/short-lived availability; product-scoped ACL/keyspace| Redis
    Gateway -->|rate-limit counters; gateway-scoped ACL/keyspace| Redis
    Order --> OrderDB[(order_schema)]
    Payment --> PaymentDB[(payment_schema)]
    Auth --> Kafka[(Kafka 4.4.0)]
    User --> Kafka
    Product --> Kafka
    Cart --> Kafka
    Order --> Kafka
    Payment --> Kafka
    Kafka --> Notify[Notification Service]
    Gateway -. service discovery .-> Discovery[Discovery Service]
    Gateway -. configuration .-> Config[Config Service]
    Auth -. configuration .-> Config
    User -. configuration .-> Config
    Product -. configuration .-> Config
    Cart -. configuration .-> Config
    Order -. configuration .-> Config
    Payment -. configuration .-> Config
    Notify -. configuration .-> Config
    Migration -. configuration .-> Config
    Migration[Flyway Migration Job] --> AuthDB
    Migration --> UserDB
    Migration --> ProductDB
    Migration --> CartDB
    Migration --> OrderDB
    Migration --> PaymentDB
```

In production, use private network paths for service, database, Redis, and Kafka traffic. TLS protects external traffic; use TLS/mTLS for internal links where the platform supports it. The diagram does not imply that application services should all have unrestricted access to every schema or Redis keyspace. Redis is a managed/shared infrastructure deployment, not a public-facing application service. There is intentionally no `cache-service` application project or API hop.

## 3. Service responsibilities and technology

| Service | Purpose and owned data | Technology baseline | Main interactions |
|---|---|---|---|
| `gateway-service` | Public routing, request limits, CORS/security headers, request IDs, coarse token verification | Java 25; Spring Boot 4.2.0; Spring Cloud 2026.0.0 Gateway; Redis for distributed rate limits | Browser ingress; routes to internal APIs |
| `swagger-service` | On-demand authenticated Swagger UI for Auth, User, Product, Cart, Order, and Payment APIs; proxies their private OpenAPI JSON and rewrites “Try it out” server URLs to the selected environment Gateway | Java 25; Spring Boot 4.2.0; Springdoc OpenAPI 3.0.1; Spring Security; Spring Cloud Config Client | Operator starts it only during testing; private access only; no Gateway route; stop it to remove the UI URL |
| Shared Redis cache platform (infrastructure, not a microservice) | Redis cluster/managed deployment, persistence/availability settings as appropriate, TLS, ACLs, capacity, backups where needed | Redis 8.12.1; deployment managed by platform/IaC | Private connection from allow-listed services; no browser access and no generic cache CRUD API |
| `discovery-service` | Private registry and health-based service lookup | Java 25; Spring Boot 4.2.0; Spring Cloud 2026.0.0; Eureka or Consul (select one) | Used by gateway and services for internal discovery |
| `config-service` | Shared and profile configuration from a classpath-native repository; no business data | Java 25; Spring Boot 4.2.0; Spring Cloud Config 2026.0.0 | Serves configuration only to authenticated internal clients; injects secret values from environment variables |
| `auth-service` | Registration, credentials, account state, roles/permissions, refresh/reset/verification tokens, role-assignment audit; `auth_schema` | Java 25; Spring Boot 4.2.0; Spring Security; JDBC/JPA; MySQL; Flyway-managed schema | Browser through gateway; emits account/security/authorization-change events |
| `user-service` | Profiles and addresses; `user_schema` | Java 25; Spring Boot 4.2.0; Spring Security method authorization; MySQL | Authenticated self-service and admin account queries; profile events |
| `product-service` | Brands, catalog, categories, tags, options, variants, inventory and reservations; `product_schema` | Java 25; Spring Boot 4.2.0; MySQL; Redis cache; Kafka | Public catalog reads; admin catalog writes; checkout inventory reserve/release |
| `cart-service` | Durable cart metadata/items in `cart_schema`; Redis-backed cart state | Java 25; Spring Boot 4.2.0; Spring Data Redis; MySQL | Reads variant/availability from product service; serves user's own cart |
| `order-service` | Orders, address/item snapshots, lifecycle, status history, checkout idempotency; `order_schema` | Java 25; Spring Boot 4.2.0; MySQL; Kafka; Resilience4j or Spring Cloud Circuit Breaker | Coordinates checkout Saga and serves order history/admin queries |
| `payment-service` | Provider-neutral transactions, refunds, webhook deduplication; `payment_schema` | Java 25; Spring Boot 4.2.0; MySQL; provider SDKs behind adapters; Kafka | Order-service calls internal payment API; provider callbacks enter a dedicated verified route |
| `notification-service` | Email/SMS delivery and templates; no authoritative business schema | Java 25; Spring Boot 4.2.0; Kafka consumer; SMTP/provider client | Consumes account/order events and retries delivery |
| `shopcentral-db-migration` | Creates schemas and applies versioned DDL; no runtime business traffic | Java 25; Spring Boot 4.2.0; Flyway 13.13.0; MySQL Connector/J 9.7.0; Maven | CI/CD or operator starts it before rollout; deployment DB credentials only |
| React web client | Customer storefront and admin UI | React 19.3.1; TypeScript 7.0.2; Vite 8.4.1; Bootstrap 5.3.9; Sass 1.108.2 | HTTPS to gateway; no direct access to private services or database |

### Shared infrastructure

| Component | Approved baseline | Use |
|---|---|---|
| MySQL | 9.7.4 LTS | One physical cluster may host isolated schemas; separate service DB accounts and grants are required |
| Redis | 8.12.1 | Shared cache infrastructure; domain services own data semantics and namespaces for catalog cache, cart state, and rate-limit counters |
| Kafka | 4.4.0 | Versioned domain events and retryable background processing |
| Docker | Engine 29.10.1; Compose 5.8.1 | Local development and container packaging |
| Kubernetes | 1.37.3; Helm 4.3.2; Kustomize 5.8.3 | Staging/production deployment baseline |
| Observability | Actuator, Micrometer/Prometheus-compatible metrics, OpenTelemetry-compatible traces, structured JSON logs | Health, performance, audit signals, tracing, and alerting |

## 4. Ownership, access, and API boundaries

- The gateway authenticates the request and applies coarse perimeter controls. Each service independently enforces role and resource authorization; gateway checks are not a substitute for service authorization.
- Auth-service owns staff role assignments and permission grants. Business services enforce stable permission codes plus resource ownership/state. The backend target includes the specialist roles in [ROLE-AND-PERMISSION-MODEL.md](ROLE-AND-PERMISSION-MODEL.md); each role remains unassignable until its service checks and negative authorization tests are delivered.
- `auth_schema` V2 stores permissions, role-permission grants, role assignability, assignment actor/expiry metadata, and the role audit trail. Specialist role definitions are seeded as non-assignable; assignment must remain blocked until the relevant service authorization checks and tests are delivered. The MVP has no role-management UI.
- A customer may access only their profile, addresses, cart, and orders. Services derive ownership from the authenticated principal, not a client-supplied user ID.
- Admin functions require an authenticated staff identity and the applicable permission on every server-side operation, plus resource ownership/state checks where relevant. `ROLE_ADMIN` is the MVP role whose explicit grants authorize the approved catalog/inventory, order, customer, and analytics operations; it does not grant access to credentials, reset tokens, or payment credentials.
- Public catalog reads do not require a customer session. Cart, checkout, order history, profile, and administrative actions require authentication.
- Each application service uses a dedicated database account restricted to its own schema. The migration runner uses a separate, temporary migration identity with DDL permissions; it must not be reused as a runtime account.
- API services do not host Swagger UIs. They provide OpenAPI JSON only on their private service interfaces for the authenticated/on-demand Swagger Service; never publish service ports or raw `/v3/api-docs` paths through public ingress. The Swagger Service is disabled/stopped outside a testing window, requires credentials, uses TLS when accessed remotely, and has no public Gateway route.
- Redis is operated as shared infrastructure, but access is restricted per service using network policy and service-specific Redis ACL users/key patterns. No application may enumerate or mutate another service's keys. It has no centralized business-logic/cache API service.
- Responses follow `/api/v1`, common request IDs, pagination limits, and the success/error shapes in the requirements. Internal APIs are not exposed as direct public routes.

## 5. Cache design and ownership

The cache is handled inside the service that owns the cached data. A dedicated cache microservice is **not recommended**: it would add a network hop and central bottleneck, make invalidation harder to coordinate, and risk turning Redis into an untyped shared data API. The separately deployed Redis platform is the cache service in the infrastructure sense; it supplies storage/availability, not domain behavior.

| Data | Owner and cache strategy | Suggested key/TTL | Source of truth and invalidation |
|---|---|---|---|
| Public product/category pages and details | Product-service cache-aside; cache only active public response models | `shopcentral:product:v1:{productId}` / `shopcentral:category:v1:{categoryId}:page:{hash}`; 5 minutes with bounded jitter | `product_schema`; evict/version-bump affected product/category keys after committed changes. Kafka invalidation can fan out to read models, but the write path must make stale data bounded even if an event is delayed |
| Product price/availability displayed in browsing/cart | Product-service short-lived cache; do not use as checkout authority | `shopcentral:inventory:v1:{variantId}`; 15-30 seconds, or omit if product freshness needs are stricter | `product_schema`; checkout always re-reads current price/availability and reserves atomically in product-service |
| Authenticated cart | Cart-service Redis-backed active state with owner-scoped keys | `shopcentral:cart:v1:{userId}`; configurable idle expiry (default 24 hours) | `cart_schema` durable cart/item snapshot is used for recovery and reconciliation. Persist each accepted mutation before returning success; Redis is the fast active representation and may be rebuilt from MySQL |
| Gateway rate-limit buckets | Gateway-owned counters using atomic Redis operations | `shopcentral:gateway:rl:v1:{policy}:{subject}`; policy window TTL | Redis counter is operational state; failure falls back to a safe bounded local limit or rejects sensitive routes rather than silently removing all protection |
| Sessions / token revocation (if Redis is selected) | Auth-service owns the meaning and key format | `shopcentral:auth:session:v1:{opaqueId}`; bounded by token/session expiry | Auth database token/session state remains authoritative; never store raw refresh/reset tokens as cache keys or values |

### Cache rules

1. Use cache-aside for read-heavy catalog data. Cache only explicitly safe response fields; do not cache personalized account/order data in shared public keys.
2. Keep key namespaces versioned and service-scoped. Use Redis ACLs, TLS, private networking, memory limits, eviction policy, and timeouts. Avoid treating logical Redis database numbers as a security boundary.
3. Use bounded TTLs with jitter to avoid synchronized expiry. On a hot-key miss, use request coalescing or a short lock where needed; never let a cache lock be correctness-critical.
4. Invalidate or version product keys only after the database transaction commits. If invalidation fails, log/metric/alert and rely on the bounded TTL; do not report the catalog mutation as successful if its authoritative DB transaction failed.
5. Cache misses and Redis outage must have explicit behavior. Catalog reads may fall back to MySQL within capacity limits; checkout and inventory decisions always call the owning service and use its transactional state.
6. Do not cache passwords, bearer tokens, raw payment data, authorization decisions for long periods, or secrets. Set strict TTLs and data minimization for any session-related value.
7. Instrument hit/miss ratio, latency, evictions, memory, connection exhaustion, invalidation lag, cart persistence failures, and fallback load. Test recovery from Redis restart/flush and MySQL unavailability.

## 6. Persistence design

| Schema | Owner | Key records |
|---|---|---|
| `auth_schema` | Auth | users, roles, permissions, role_permissions, user_roles, user_role_audit, refresh_tokens, password_reset_tokens, email_verification_tokens |
| `user_schema` | User | user_profiles, user_addresses |
| `product_schema` | Product | brands, categories, products, tags, product options/variants, inventory, reservations, images |
| `cart_schema` | Cart | carts, cart_items |
| `order_schema` | Order | orders, address/item snapshots, status history, checkout idempotency |
| `payment_schema` | Payment | payment_transactions, refunds, provider_webhook_events |

Use the ER diagrams and relational constraints in [ER-DIAGRAMS.md](../database/ER-DIAGRAMS.md). Cross-schema identifiers are resolved by internal APIs/events and are not relational foreign keys. The order and payment schema both contain an `order_id` logical reference; order-service remains authoritative for order state and payment-service for provider transaction state.

### Event reliability recommendation

For reliable event publishing, implement the transactional outbox pattern in event-producing schemas (at minimum order and product; also auth/user/payment as needed). The current migration set does not include outbox tables. Add them through new versioned migrations before relying on database-commit-plus-Kafka publication; do not claim atomic delivery with a direct dual write.

## 7. Checkout Saga

```mermaid
sequenceDiagram
    actor Customer
    participant UI as React Client
    participant GW as Gateway
    participant O as Order Service
    participant C as Cart Service
    participant U as User Service
    participant P as Product/Inventory Service
    participant Pay as Payment Service
    participant K as Kafka

    Customer->>UI: Confirm checkout
    UI->>GW: POST /api/v1/orders + Idempotency-Key
    GW->>O: Authenticated request + requestId
    O->>O: Check ownership and idempotency key
    O->>C: Validate current cart
    O->>U: Validate selected address belongs to user
    O->>P: Revalidate price/availability and reserve variants
    P-->>O: Reservation IDs and authoritative prices
    O->>O: Persist order, snapshots, status, idempotency result
    O->>Pay: Create payment intent using a derived idempotency key
    Pay->>Pay: Persist transaction before provider request
    Pay-->>O: Pending/authorized/failed result
    alt Payment accepted
        O->>O: Transition order to CONFIRMED/PAID per provider result
        O->>P: Commit reservation after confirmed capture
        O->>C: Mark cart checked out
        O->>K: Publish OrderPlaced/PaymentUpdated (via outbox)
        O-->>GW: Order response
        GW-->>UI: Success + requestId
    else Payment failed or timed out
        O->>P: Release reservation (compensation)
        O->>O: Mark order failed/cancelled according to lifecycle policy
        O->>K: Publish checkout failure event (via outbox)
        O-->>GW: Safe error or pending result; same key can be queried/retried
    end
```

### Saga invariants

1. Reusing an idempotency key with the same request returns the original result. Reusing it with a different request hash returns `409`.
2. Inventory is reserved with an expiry and updated atomically using row locking or optimistic version checks; it is not decremented through a read-then-write race.
3. Order totals are calculated from authoritative catalog prices. Client-submitted totals are display-only and are never trusted.
4. Provider calls and webhooks are idempotent. A timeout is an unknown outcome, not proof of failure; reconcile/query provider state before issuing a second charge.
5. Compensation is retriable and observable. Reservation expiry is a backstop, not the only failure-recovery mechanism.

## 8. Operations and deployment

1. Build immutable service and frontend images; scan dependencies, secrets, and images.
2. Apply environment configuration from the matching `qa`, `uat`, or `prod` secret/config source. Do not bake credentials into images or source.
3. Run the migration job once per deployment using a DDL-capable migration identity. Stop rollout on migration failure.
4. Roll out compatible application versions using readiness probes and backward-compatible expand/migrate/contract DDL.
5. Verify health, metrics, and error rates; retain rollback-compatible application releases.
6. Keep database and broker endpoints private; use persistent storage and tested backups.
7. Deploy/start the Swagger Service only for an authorized QA/UAT/production test window, restrict it to VPN/private ingress, supply environment-specific credentials and Gateway URL, then stop/remove it afterward.

The migration runner's `dev` profile targets native MySQL at `localhost:3306` and is for local work only. Start Config Server before migration or service clients. Config Server secrets are environment-injected and must not be stored in tracked files. Staging and production migration credentials must be scoped, rotated, and provided by a secret manager.

## 9. Performance, resilience, and observability

- Autoscale stateless services on resource saturation and request load. Keep state in service-owned databases, Redis, or Kafka.
- Apply bounded timeouts, limited retries with jitter, circuit breakers, and bulkheads to synchronous dependencies. Do not retry non-idempotent actions without idempotency protection.
- Cache public catalog reads with explicit TTLs and mutation invalidation. Do not use shared cache keys for personalized responses. Cart state is persisted to `cart_schema` and reconstructed into Redis when necessary.
- Use liveness to detect a stuck process and readiness to gate traffic on essential dependencies; avoid making optional Kafka/email outages restart otherwise healthy services.
- Carry `requestId` across HTTP calls and event metadata. Record latency/error/saturation, authentication failures, rate-limit counts, inventory conflicts, Saga step outcomes, payment state, and outbox lag.
- Alert on elevated 5xx, login abuse, checkout compensation failures, stale reservations, failed migrations, outbox/Kafka lag, database exhaustion, and payment reconciliation discrepancies.

## 10. Decisions to confirm before implementation

The requirements leave some implementation-level choices open. Lock these in ADRs before coding:

1. Choose Eureka or Consul; do not operate both.
2. Choose JWT signing model/key rotation and cookie/CSRF mechanism. Recommended browser model: short-lived access and rotating refresh credentials in `Secure`, `HttpOnly`, appropriately `SameSite` cookies, explicit CSRF protection for state-changing requests, and no tokens in `localStorage`.
3. Decide whether gateway or order-service orchestrates checkout. This design assigns Saga ownership to order-service.
4. Add outbox tables and define Kafka topic/event schema compatibility before publishing business events.
5. Specify whether payment authorization or capture happens before inventory commit and define an explicit unknown-provider-outcome reconciliation process.
6. Validate the selected framework/library patch versions against official compatibility and support matrices before release.
