# ShopCentral User, Admin, and Service Flows

> **Status:** This document contains the broader target/design flows; some described capabilities (for example email verification, password reset, cookies, Kafka/Redis-backed behavior, and notification delivery) are not part of the currently verified API. Use [FRONTEND-FLOWS-AND-API-GUIDE.md](FRONTEND-FLOWS-AND-API-GUIDE.md) for implemented endpoints and [FINAL-TEST-REPORT.md](../testing/FINAL-TEST-REPORT.md) for live evidence and limitations.

## 1. Roles and authorization model

| Actor | Authentication | Permitted operations |
|---|---|---|
| Visitor | None | Browse/search/filter/paginate active catalog; register; request password reset |
| Customer (`ROLE_USER`) | Authenticated account | View/update own profile; manage own addresses; manage own cart; checkout; view own orders; cancel only when order policy permits |
| Administrator (`ROLE_ADMIN`) | Authenticated admin account | All explicitly allowed customer support operations plus catalog/category/variant/inventory management, order search and valid status transitions, customer search/deactivation, dashboard metrics |
| Specialist store staff | Authenticated staff account | Backend target with job-scoped permissions; role definitions remain non-assignable until matching checks are implemented |
| Service identity | Short-lived workload identity or mTLS/service credential | Call only the internal APIs and topics needed for its service responsibility |
| Operator/migration identity | Human/CI-controlled privileged access | Execute reviewed migrations; not used by runtime services |
| External provider | Provider credential/signature | Payment or notification integration only; not a ShopCentral user role |

The current schema makes only `ROLE_USER` and `ROLE_ADMIN` assignable. The backend target adds the least-privilege roles in [ROLE-AND-PERMISSION-MODEL.md](ROLE-AND-PERMISSION-MODEL.md), but they remain disabled until each service's authorization checks are released and tested.

### Authorization rules

- The backend, not React route guards, is authoritative for authorization.
- Service methods check both role and resource ownership. For customer requests, derive `userId` from a validated token/principal and ignore or reject a conflicting client-supplied owner ID.
- Admin functions are protected individually; hiding an admin button is not access control.
- Public registration always creates a `ROLE_USER`. The browser cannot supply a role, account status, or lockout state.
- No admin operation may read password hashes, refresh-token hashes, password-reset tokens, or provider credentials.
- The refined MVP grants administrators search/deactivation, not arbitrary credential changes or self-promotion. No role-assignment API or UI is exposed; initial staff role grants/revokes use a controlled, audited operator/bootstrap process.
- `auth_schema` V2 stores the permission catalog, role grants, assignment metadata, and audit history. `ROLE_USER` and `ROLE_ADMIN` are assignable; specialist role records are seeded with `is_assignable = FALSE` and must be rejected by application code until their authorization implementation is released.
- Initial `ROLE_ADMIN` provisioning is an audited bootstrap/operator action; the MVP admin UI cannot assign roles or edit permission definitions.
- Account deactivation revokes active refresh tokens and is enforced by services through token/account state policy; do not rely solely on UI logout.

## 2. Customer registration and account changes

### Registration

```mermaid
sequenceDiagram
    actor Visitor
    participant UI as React
    participant GW as Gateway
    participant A as Auth Service
    participant U as User Service
    participant K as Kafka
    participant N as Notification Service

    Visitor->>UI: Submit email and password
    UI->>GW: POST /api/v1/auth/register
    GW->>A: Validate request and apply auth rate limits
    A->>A: Normalize email; validate password; hash with BCrypt
    A->>A: Create PENDING_VERIFICATION user and ROLE_USER assignment
    A->>A: Store hash of single-use verification token
    A->>U: Create empty profile (idempotent, using user ID)
    A->>K: Publish AccountRegistered (outbox recommended)
    K->>N: Consume event and send verification link
    A-->>UI: Generic registration result
    Visitor->>UI: Open verification link
    UI->>GW: POST /api/v1/auth/verify-email with token
    GW->>A: Verify token hash, expiry, and one-time use
    A->>A: Mark account ACTIVE and consume token
    A-->>UI: Verification success
```

**Failure handling:** A duplicate email returns a generic response that does not disclose account details. Profile creation and event publishing must be retry-safe. If account creation spans schemas, use an idempotent workflow; do not attempt a cross-schema transaction. Expired verification tokens can be replaced through a rate-limited resend flow.

### Customer profile, password, and address updates

1. The customer signs in and requests an owned profile/address resource.
2. Gateway validates session/token and request limits; user-service checks the principal's ownership.
3. Profile fields are validated and updated in `user_schema`. Authentication email/password are not changed through this endpoint.
4. Address create/update/delete operations enforce ownership and the one-default-per-type rule.
5. A password change goes only to auth-service, requires current authentication or a valid reset token, stores a new password hash, revokes refresh sessions, and emits an audit/security event.
6. An email change (if enabled) is a separate verified workflow: reserve/validate the new normalized address, confirm it through a single-use token, then update auth identity and invalidate sessions. Until implemented, treat email as immutable in profile APIs.
7. Data export/deletion requests follow retention policy and are tracked; financial/order records may need retention or pseudonymization rather than hard deletion.

Customers cannot change roles, account status, another user's profile/address, inventory, order status, or payment state.

## 3. Customer login and permitted operations

```mermaid
sequenceDiagram
    actor Customer
    participant UI as React
    participant GW as Gateway
    participant A as Auth Service
    participant R as Redis

    Customer->>UI: Submit email/password
    UI->>GW: POST /api/v1/auth/login
    GW->>R: Apply per-IP/per-account rate limit
    GW->>A: Forward over private service channel
    A->>A: Verify account state and BCrypt password
    alt Valid and active
        A->>A: Issue short access credential and rotate refresh token
        A-->>UI: Set Secure HttpOnly cookies + CSRF token
        UI-->>Customer: Authenticated storefront
    else Invalid, disabled, or locked
        A-->>UI: Generic authentication failure
    end
```

**Session lifecycle:** access tokens expire within 15 minutes by default. Refresh is single-use and rotates the refresh token. Reuse of a revoked refresh token revokes the token family/session and creates an alert. Logout revokes the active refresh token and clears cookies. Password change/reset and account deactivation revoke sessions. Avoid token storage in browser local storage.

After login, a customer may:

| Capability | Rule |
|---|---|
| Browse catalog | Public read; login not required |
| View/edit profile and addresses | Own resources only |
| Add/update/remove cart items | Own cart only; server verifies active variant and quantity |
| Checkout | Own cart/address; server recalculates totals and reserves inventory |
| View orders | Own orders only; enforce ownership in order-service query |
| Cancel order | Only before shipment and when current order state allows it |
| Request password reset/logout | Own identity/session only |

## 4. Admin login and operations

Admin login uses the same auth service and endpoint as customer login. Account role is loaded from authoritative server-side data/claims, never from a role selected in the UI. Admin login should have stricter rate limits and MFA as a production hardening requirement; MFA is not included in the refined MVP and must be planned before exposing high-impact operations to the public internet.

After successful authentication, the UI may present admin routes. Each request still requires `ROLE_ADMIN` and the appropriate resource permission at the owning service.

| Admin operation | Owning service | Guardrails |
|---|---|---|
| Create/update/activate/deactivate products, categories, tags, variants | Product | Validate fields/SKU uniqueness; audit before/after values; invalidate cache |
| Adjust inventory and low-stock threshold | Product | Validate non-negative quantities; record actor/reason; do not expose direct SQL |
| Search all orders and view lifecycle | Order | Paginate; minimize PII; audit sensitive access |
| Change order status | Order | Enforce allowed transitions; record status history and reason; trigger inventory/payment compensation as required |
| Search/deactivate customer accounts | User/Auth | Restrict returned PII; require reason; revoke sessions on deactivation |
| View dashboard metrics | Admin aggregation/read model | Aggregate from APIs/events; never query other services' schemas |

Admins cannot view passwords/tokens or directly mark a payment as successful. Payment status comes from the payment provider adapter and verified callback/reconciliation. Admin refund requests are subject to an explicit permission and confirmation policy; the UI must not expose arbitrary provider operations.

## 5. Core customer journey: catalog to order

1. **Catalog:** React calls gateway public catalog endpoints. Product-service checks Redis, queries `product_schema` on a cache miss, and returns a bounded page. Search and sorting use validated allow-lists.
2. **Cart:** React submits variant ID and quantity. Cart-service verifies the variant with product-service, persists the accepted mutation to `cart_schema`, and updates Redis as its fast active representation. Redis key: `shopcentral:cart:v1:{userId}`. The service returns success only after durable persistence succeeds; if Redis is unavailable, it may serve/rebuild from MySQL or return a retryable error, but must not silently lose a cart mutation.
3. **Checkout:** React sends selected address and required `Idempotency-Key`. Order-service orchestrates the Saga (see [SYSTEM-DESIGN.md](SYSTEM-DESIGN.md#7-checkout-saga)).
4. **Payment:** Payment-service persists an idempotent transaction and invokes the selected provider adapter. Browser-supplied payment totals are never authoritative.
5. **Completion:** Order-service commits/releases reservations based on verified payment state, updates the order history, and publishes versioned order events.
6. **Notification:** Notification-service consumes events and sends email asynchronously with bounded retries. Email outage does not block checkout.
7. **Order history:** Order-service returns only the current customer's orders; admin search uses a separately protected query path.

## 6. Service communication patterns

### Synchronous REST

Use private, authenticated REST when the caller requires an immediate answer:

- Gateway -> owning application service for browser APIs
- Order -> cart to validate current cart, user-service to verify selected address, product-service to price/reserve inventory, payment-service to initiate payment
- Cart -> product-service to validate variant and availability
- Admin UI -> owning services for catalog, order, and customer operations

Every call has a deadline, bounded retry policy, circuit breaker, and propagated `requestId`. Retries for mutations are allowed only with an idempotency key. Internal service endpoints are not routed as public API endpoints.

### Kafka events

Use Kafka for facts that have already happened and for decoupled work:

| Event family | Producer | Typical consumers |
|---|---|---|
| `AccountRegistered`, `AccountActivated`, `AccountDeactivated`, `PasswordChanged` | Auth | Notification, audit/security analytics |
| `ProfileUpdated`, `AddressChanged` | User | Optional read models |
| `ProductCreated`, `ProductUpdated`, `InventoryChanged`, `InventoryLow` | Product | Search/read models, analytics, notifications |
| `OrderPlaced`, `OrderStatusChanged`, `OrderCancelled` | Order | Notification, analytics |
| `PaymentAuthorized`, `PaymentCaptured`, `PaymentFailed`, `RefundUpdated` | Payment | Order, notification, analytics |

Event envelopes include `eventId`, `eventType`, schema version, aggregate ID, occurred-at timestamp, and correlation/request ID. Consumers persist deduplication state or otherwise ensure idempotent side effects. Use an outbox to avoid losing events between a DB commit and broker publication. Define retention, retry topics, dead-letter handling, schema compatibility, and replay procedures before production.

### Cache behavior

There is no standalone cache microservice/API. Redis is a shared private infrastructure platform; product-service, cart-service, and gateway each connect with their own ACL user/key prefix and implement their own cache policy.

| Caller | Redis use | Read/write behavior | Failure behavior |
|---|---|---|---|
| Product-service | Public catalog/category cache; short-lived availability display | Cache-aside reads; invalidate/version keys after committed catalog writes | Read from MySQL if capacity permits; stale data remains bounded by TTL; checkout still checks live price and inventory |
| Cart-service | Active per-user cart state | Persist each accepted mutation in `cart_schema` and maintain Redis hot state; rebuild Redis after a miss | Reconstruct from DB; if durable persistence fails, return an error rather than acknowledge the mutation |
| Gateway | Distributed route/IP/account rate-limit counters | Atomic increment/expiry for configured buckets | Preserve a bounded local limit or fail closed for sensitive routes; never silently disable auth/payment protection |

Use namespaced/versioned keys, bounded TTL with jitter, connection/read/write timeouts, ACL restrictions, TLS, and memory limits. Never cache raw credentials/payment details or reuse a public cache key for personalized data. Monitor hit ratio, latency, evictions, invalidation lag, and fallback load. Redis is not the source of truth for order, payment, account, or inventory state.

### Data and identity boundaries

- Do not share database credentials or query another service's schema.
- Event payloads contain the minimum required data; avoid credentials, raw tokens, payment details, and unnecessary PII.
- A service account may call only its explicitly granted internal APIs and consume only required topics.
- Use TLS, workload identity/service credentials, authorization by service and topic, and secret rotation.

## 7. API authorization checklist

For every endpoint document and test:

1. Is it public, authenticated customer, or admin-only?
2. Which service owns the resource and authorization decision?
3. Is ownership checked against the authenticated principal?
4. Does mutation require an idempotency key?
5. Are field-level changes restricted (e.g. users cannot set their own role/status)?
6. Are list endpoints paginated and protected against bulk enumeration?
7. Are audit events and safe error responses emitted?

## 8. Open behavior decisions

Before implementation, agree on:

- Admin MFA requirement and enrollment/recovery controls.
- Email immutability or exact email-change verification flow.
- Whether administrators may initiate refunds and under which approval thresholds.
- Exact customer cancellation window and order transition table.
- Account deletion versus pseudonymization/retention policy.
- Cookie domain, `SameSite` value, CSRF token mechanism, and frontend/API origin layout.
- How dashboard metrics are aggregated without cross-schema reads.
