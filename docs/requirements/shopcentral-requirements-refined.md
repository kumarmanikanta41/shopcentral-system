# ShopCentral Requirements Specification

## 1. Document Purpose

This document defines the functional scope, quality requirements, architecture constraints, and MVP acceptance criteria for ShopCentral. It is the source of truth for implementation decisions and sprint acceptance.

**Document status:** Draft for implementation  
**Primary runtime:** Local development and containerized deployments  
**Target users:** Customers, administrators, and system operators

---

## 2. Product Overview

ShopCentral is a responsive e-commerce platform built with a React frontend and Spring Boot/Spring Cloud microservices.

The MVP provides:
- Email/password authentication and role-based authorization
- Product catalog browsing, filtering, variants, and inventory visibility
- Persistent shopping carts
- Checkout and order lifecycle management
- Stripe/PayPal-compatible payment adapters with mock and sandbox providers
- User profiles and shipping addresses
- Administrative product, order, and customer operations
- Per-service database schemas managed by Flyway
- Redis-backed cache and cart state
- Docker-based local deployment

### 2.1 System Actors and Identities

| Actor | Identity type | MVP access |
|---|---|---|
| Visitor | Human, unauthenticated | Public active catalog, registration, login, and password-reset initiation |
| Customer | Human account with `ROLE_USER` | Own profile, addresses, cart, checkout, and orders |
| Store administrator | Human account with `ROLE_ADMIN` | Approved catalog/inventory, order, customer-account, and dashboard operations |
| Specialist store staff | Human account with a job-specific role | Backend milestone; least-privilege catalog, fulfillment, order support, finance, or read-only reporting access |
| Platform operator/DBA | Trusted workforce identity outside customer RBAC | Infrastructure/database operation via separately controlled accounts; not a ShopCentral customer role |
| Service workload | Non-human service identity | Authenticated service-to-service API and topic access only; never a human role |
| External provider | External organization/system | Payment/email integrations authenticate using provider credentials/signatures, not ShopCentral user roles |

Authentication establishes identity; authorization determines whether that actor may perform an action on a specific resource. A visitor is not a role, and service/operator identities are not assigned `ROLE_USER` or `ROLE_ADMIN`.

---

## 3. Goals and Non-Goals

### 3.1 Goals

| ID | Goal |
|---|---|
| G-01 | Provide independently deployable services with clear ownership boundaries |
| G-02 | Keep customer, payment, and administrative data protected |
| G-03 | Support horizontal scaling and graceful degradation |
| G-04 | Provide a responsive, accessible web experience |
| G-05 | Make migrations, environment configuration, and observability repeatable |

### 3.2 Non-Goals for MVP

- Native mobile applications
- A proprietary payment gateway
- Real-time inventory synchronization across external sales channels
- Warehouse, ERP, or supplier management
- Multi-tenancy
- AI/ML recommendations
- Marketplace or vendor onboarding
- Advanced shipping-carrier rate and label automation

---

## 4. Scope and Delivery Priorities

### 4.1 MVP Scope

| Area | Included |
|---|---|
| Identity | Registration, login, logout, refresh, password reset, roles |
| Catalog | Products, categories, variants, search, filters, pagination |
| Cart | Authenticated cart persistence, quantities, totals |
| Checkout | Address selection, inventory reservation, order creation |
| Payment | Mock provider and provider adapter with idempotency |
| Orders | Status lifecycle, history, cancellation, admin updates |
| Users | Profile and address management |
| Administration | Product, category, variant, order, and user management |
| Operations | Docker Compose, health checks, metrics, structured logs |

### 4.2 Post-MVP

- PayPal live integration and additional payment providers
- Guest cart merge on login
- Wishlist/favorites
- MFA for administrator accounts
- Real carrier integration
- Advanced sales analytics and reporting
- Service mesh

---

## 5. Assumptions and Dependencies

1. A user is an individual account; multi-tenancy is not supported.
2. One active inventory quantity is tracked per product variant.
3. Prices are stored and calculated in the smallest currency unit; currency is configured per deployment.
4. Taxes are not dynamically calculated for MVP; a configurable fixed tax rate may be used.
5. The MVP payment path uses a mock adapter; live provider credentials are not required for local acceptance.
6. Email delivery uses a stub/provider adapter. Delivery success is not assumed when a provider call is unavailable.
7. Kafka is used for non-blocking domain events. Each service must remain usable if notifications or reporting are unavailable.
8. External services are replaceable behind interfaces and must not be called with secrets from the frontend.

---

## 6. Functional Requirements

### 6.1 Authentication and Authorization

| ID | Requirement |
|---|---|
| AUTH-001 | A visitor shall register using a unique email and password. |
| AUTH-002 | The system shall reject weak passwords below the configured complexity rules. |
| AUTH-003 | A registered user shall authenticate with email and password. |
| AUTH-004 | Successful authentication shall issue a short-lived access token and rotated refresh token. |
| AUTH-005 | The system shall invalidate a refresh token after it is used or the session is revoked. |
| AUTH-006 | A user shall be able to log out and revoke the active refresh token. |
| AUTH-007 | Password resets shall use a single-use, expiring token delivered through the notification adapter. |
| AUTH-008 | Password changes shall revoke existing refresh tokens. |
| AUTH-009 | The system shall support `ROLE_USER`, `ROLE_ADMIN`, and the defined least-privilege specialist roles; authorization shall be enforced server-side. |
| AUTH-010 | Repeated failed login attempts shall trigger a configurable temporary lockout. |
| AUTH-011 | Roles shall grant explicit permissions; authorization shall default to deny and be enforced by the service that owns the requested resource. |
| AUTH-012 | Public registration shall assign only `ROLE_USER`; callers cannot submit or change their role, account status, or permissions. |
| AUTH-013 | Role grants and revocations shall record the subject, actor where available, role, time, and reason; unauthorized self-grant or privilege escalation shall be rejected. |
| AUTH-014 | The MVP shall not expose permission-catalog editing or staff-role assignment in the public/admin UI. Initial `ROLE_ADMIN` provisioning shall use a controlled, audited bootstrap process. |
| AUTH-015 | Role revocation or account deactivation shall revoke refresh sessions; stale access authorization shall be rejected within the configured access-token validity window (maximum 15 minutes). |
| AUTH-016 | Service workloads shall use distinct non-human identities and narrowly scoped API/topic permissions, separate from customer and staff roles. |

### 6.2 Product Catalog

| ID | Requirement |
|---|---|
| PROD-001 | An administrator shall create, update, activate, and deactivate products. |
| PROD-002 | A product shall belong to at least one category and shall expose name, description, base price, SKU, and status. |
| PROD-003 | A product may have size, color, or other configured variants, each with a unique SKU and independent inventory. |
| PROD-004 | Customers shall search products by keyword. |
| PROD-005 | Customers shall filter products by category, price range, availability, and tags. |
| PROD-006 | Catalog results shall support deterministic sorting and server-side pagination. |
| PROD-007 | Product detail responses shall include variants and current availability. |
| PROD-008 | Catalog mutations shall invalidate affected Redis cache entries. |

### 6.3 Shopping Cart

| ID | Requirement |
|---|---|
| CART-001 | An authenticated user shall add a product variant to the cart. |
| CART-002 | A user shall increase, decrease, or remove cart quantities. |
| CART-003 | The system shall reject a quantity when it exceeds available stock. |
| CART-004 | Cart contents shall persist across browser sessions. |
| CART-005 | The cart shall calculate item subtotals, tax, shipping, and grand total. |
| CART-006 | Cart data shall be stored in Redis as primary state with database metadata as a recovery/audit record. |
| CART-007 | The system shall return a conflict if a cart item becomes unavailable during checkout. |

### 6.4 Checkout and Orders

| ID | Requirement |
|---|---|
| ORDER-001 | A user shall create an order from an existing cart and selected shipping address. |
| ORDER-002 | Checkout shall validate the cart, reserve inventory, create the order, and initiate payment atomically or with compensating recovery. |
| ORDER-003 | The system shall assign each order a unique human-readable order number. |
| ORDER-004 | The order lifecycle shall be `PENDING -> CONFIRMED -> PAID -> SHIPPED -> DELIVERED`, with `CANCELLED` as a terminal exception state. |
| ORDER-005 | A user shall view order history and order details only for owned orders. |
| ORDER-006 | An administrator shall view all orders and update only valid lifecycle transitions. |
| ORDER-007 | Cancellation before shipment shall release inventory reservations. |
| ORDER-008 | Checkout, payment, and inventory operations shall use idempotency keys to prevent duplicate work. |

### 6.5 Payment

| ID | Requirement |
|---|---|
| PAY-001 | The payment service shall expose a provider-neutral payment interface. |
| PAY-002 | MVP shall include a mock/sandbox provider adapter suitable for automated testing. |
| PAY-003 | Card or account credentials shall be collected or tokenized by the provider; raw payment credentials shall not be persisted. |
| PAY-004 | Provider webhooks shall verify signatures before processing events. |
| PAY-005 | The system shall process duplicate webhook events idempotently. |
| PAY-006 | Authorized, captured, failed, refunded, and cancelled states shall be stored by the payment service. |
| PAY-007 | The system shall support full or partial refund requests through the provider adapter. |
| PAY-008 | Live Stripe or PayPal-specific configuration shall remain in environment-specific secret storage. |

### 6.6 Inventory

| ID | Requirement |
|---|---|
| INV-001 | Inventory shall be tracked at product-variant level. |
| INV-002 | Checkout shall reserve inventory for a configurable timeout. |
| INV-003 | Expired or cancelled reservations shall be released. |
| INV-004 | Payment failure or order cancellation shall release all remaining reservations. |
| INV-005 | The system shall emit inventory and order domain events through Kafka. |
| INV-006 | A low-stock threshold shall be configurable per variant. |

### 6.7 Profiles and Addresses

| ID | Requirement |
|---|---|
| USER-001 | A user shall view and edit profile attributes excluding authentication secrets. |
| USER-002 | A user shall create, update, and delete own shipping addresses. |
| USER-003 | A user shall mark one address as the default shipping address. |
| USER-004 | An administrator shall view and deactivate accounts. |
| USER-005 | The system shall support personal-data export/deletion requests subject to legal retention rules. |

### 6.8 Notifications

| ID | Requirement |
|---|---|
| NOTIFY-001 | The system shall send registration verification and password reset notifications. |
| NOTIFY-002 | The system shall send order confirmation and cancellation notifications. |
| NOTIFY-003 | Notification delivery shall be asynchronous and retryable. |
| NOTIFY-004 | Notification templates shall not embed secrets or passwords. |

### 6.9 Administration

| ID | Requirement |
|---|---|
| ADMIN-001 | The admin UI shall require `ROLE_ADMIN` for every protected operation. |
| ADMIN-002 | Administrators shall manage products, categories, variants, and inventory. |
| ADMIN-003 | Administrators shall search orders and apply permitted status transitions. |
| ADMIN-004 | Administrators shall search and deactivate customer accounts. |
| ADMIN-005 | The dashboard shall show order count, sales, active user count, and low-stock count. |

---

## 7. Microservices and Data Ownership

| Service | Responsibility | Owned schema/state |
|---|---|---|
| `gateway-service` | Routing, authentication enforcement, rate limits, common headers | Redis rate-limit state |
| `discovery-service` | Service registration and discovery | External registry |
| `config-service` | Environment configuration | Git-backed configuration repository |
| `auth-service` | Accounts, credentials, refresh tokens, password resets | `auth_schema` |
| `user-service` | Profiles and addresses | `user_schema` |
| `product-service` | Catalog, variants, categories, inventory | `product_schema` |
| `cart-service` | Shopping cart | Redis primary state; `cart_schema` metadata |
| `order-service` | Orders and lifecycle | `order_schema` |
| `payment-service` | Provider transactions and refunds | `payment_schema` |
| `notification-service` | Email/SMS and templates | Kafka consumers; no authoritative business state |

Services shall not query another service's schema directly. Integration shall use REST for synchronous queries and Kafka events for domain changes.

---

## 8. API Requirements

### 8.1 URL and HTTP Semantics

- Public APIs shall use `/api/v1/<resource>`.
- Read operations shall use `GET`; create operations shall use `POST`; replacements shall use `PUT`; partial updates shall use `PATCH`; deletes shall use `DELETE`.
- State-changing operations shall accept an optional `Idempotency-Key`; payment, checkout, refund, and reservation operations shall require it.
- Pagination shall use `page` (zero-based) and `size`.
- Default page size shall be `20`; maximum page size shall be `100`.

### 8.2 Response Format

Success:
```json
{
  "success": true,
  "data": {},
  "timestamp": "2026-01-15T10:30:00Z",
  "requestId": "uuid"
}
```

Error:
```json
{
  "success": false,
  "error": {
    "code": "VALIDATION_FAILED",
    "message": "Request validation failed",
    "fieldErrors": {}
  },
  "timestamp": "2026-01-15T10:30:00Z",
  "requestId": "uuid"
}
```

Status mappings:
- `400` invalid syntax or malformed request
- `401` missing or invalid credentials
- `403` authenticated caller lacks permission
- `404` resource does not exist or is not visible
- `409` state or uniqueness conflict
- `422` syntactically valid but semantically invalid request
- `429` rate limit exceeded
- `500` unexpected server failure without internal details

---

## 9. Database and Migration Requirements

| ID | Requirement |
|---|---|
| DB-001 | MySQL 9.7.4 LTS or later compatible LTS release shall be the authoritative relational data store for MVP. |
| DB-002 | Each service shall own a separate MySQL schema. |
| DB-003 | Flyway migrations shall be versioned independently per service. |
| DB-004 | Each schema shall use an explicit Flyway history table. |
| DB-005 | Production and higher environments shall disable Flyway clean operations. |
| DB-006 | Migration changes shall be forward-compatible and shall not include production sample data. |
| DB-007 | Database accounts shall have only the permissions required by their service. |
| DB-008 | Schema migrations shall be tested from an empty database and against the prior migration version. |
| DB-009 | `auth_schema` shall store a permission catalog, role-permission grants, assignability state, and an audit trail for user-role assignments. |

Required schemas:
- `auth_schema`
- `user_schema`
- `product_schema`
- `cart_schema`
- `order_schema`
- `payment_schema`

Cross-schema foreign keys are prohibited.

---

## 10. Redis and Eventing Requirements

| ID | Requirement |
|---|---|
| REDIS-001 | Redis shall be used for cache, cart state, sessions, and rate-limit counters. |
| REDIS-002 | Redis keys shall be namespaced and documented. |
| REDIS-003 | Redis failures shall not cause silent data loss in authoritative operations. |
| REDIS-004 | Catalog cache entries shall expire and invalidate on product/category mutations. |
| REDIS-005 | Cart state shall have a configurable expiry and a reconciliation mechanism. |
| EVENT-001 | Kafka topics shall use event names and versioned schemas. |
| EVENT-002 | Consumers shall be idempotent and retriable. |
| EVENT-003 | Domain events shall contain an event ID, event type, aggregate ID, and timestamp. |
| EVENT-004 | Notification delivery shall not be required for checkout to complete. |

---

## 11. Security Requirements

### 11.1 Mandatory Controls

| ID | Requirement |
|---|---|
| SEC-001 | All external communication shall use HTTPS/TLS 1.2 or newer. |
| SEC-002 | Passwords shall use BCrypt with cost 12 or a stronger approved adaptive algorithm. |
| SEC-003 | Access tokens shall expire within 15 minutes by default. |
| SEC-004 | Refresh tokens shall be single-use, securely random, hashed at rest, and revoked on reuse/logout. |
| SEC-005 | Authorization shall use server-side role and resource checks. |
| SEC-006 | Admin operations shall require `ROLE_ADMIN` and server-side request validation. |
| SEC-007 | Secrets shall be supplied through environment variables or a secret manager, never committed to source control. |
| SEC-008 | SQL interactions shall use parameterized queries or ORM bindings. |
| SEC-009 | HTML output shall be encoded and protected by a restrictive Content Security Policy. |
| SEC-010 | State-changing browser requests shall use CSRF protection or secure SameSite cookies. |
| SEC-011 | Auth and payment endpoints shall have stricter rate limits than general APIs. |
| SEC-012 | Every request shall have a bounded size and timeout. |
| SEC-013 | Logs shall mask PII and payment secrets and shall not include stack traces or credentials. |
| SEC-014 | Audit logs shall record security events and administrative mutations. |
| SEC-015 | Payment credentials shall never enter application logs or customer-facing responses. |
| SEC-016 | Actuator and administrative endpoints shall not be anonymously accessible in deployed environments. |

### 11.2 Required Security Headers

- `Content-Security-Policy`
- `Strict-Transport-Security`
- `X-Content-Type-Options: nosniff`
- `X-Frame-Options: DENY`
- `Referrer-Policy: strict-origin-when-cross-origin`
- `Permissions-Policy`

### 11.3 Environment Secrets

Development may use local, disposable credentials. Staging and production shall use separate database users and a secret manager. No environment shall ship with default production credentials.

---

## 12. Resilience and Performance

| ID | Requirement |
|---|---|
| PERF-001 | The 95th-percentile latency for catalog list/detail and cart operations shall be below 500 ms under the MVP load. |
| PERF-002 | The system shall support at least 1,000 concurrent users and 100 concurrent active checkout sessions. |
| PERF-003 | Inter-service calls shall have timeouts and bounded retries. |
| PERF-004 | Each service shall implement circuit breakers for synchronous dependencies. |
| PERF-005 | Non-critical notification and analytics failures shall not block customer checkout. |
| PERF-006 | Health endpoints shall distinguish liveness from readiness. |
| PERF-007 | Readiness shall fail if required database or security dependencies are unavailable. |

Performance targets are measured in QA with representative data and shall exclude cold container startup time.

---

## 13. Availability and Observability

- MVP target availability is 99.9% for ShopCentral's public entry point, excluding approved maintenance windows.
- Services shall expose `/actuator/health/liveness` and `/actuator/health/readiness`.
- Logs shall be structured JSON and include `timestamp`, `requestId`, `service`, `level`, and `message`.
- The system shall export metrics for latency, error rate, saturation, auth failures, rate-limit hits, checkout failures, and cache operations.
- Distributed traces shall propagate a correlation ID across synchronous and Kafka messages where supported.
- Critical alerts shall be defined for database outage, Redis outage, elevated 5xx rate, payment failure rate, and migration failure.

---

## 14. Frontend Requirements

- React 19.3.1 shall be used.
- Bootstrap 5.3.9 and Sass 1.108.2 shall provide a responsive, keyboard-accessible interface.
- TypeScript 7.0.2 and Vite 8.4.1 shall be used for the frontend build.
- Breakpoints shall support mobile, tablet, and desktop layouts.
- Protected routes shall validate authentication and role.
- Access tokens shall not be persisted in `localStorage`.
- API calls shall use a centralized client with timeout and error handling.
- Forms shall provide inline validation and accessible error summaries.
- Loading, empty, error, retry, and permission-denied states shall be implemented.
- Return-to URL behavior shall be constrained to local application routes.

---

## 15. Configuration and Deployment

### 15.1 Profiles

| Profile | Purpose |
|---|---|
| `qa` | Automated functional/security testing |
| `sit` | System integration testing |
| `uat` | Business validation in production-like configuration |
| `prod` | Production configuration |

A local profile may use Docker Compose for development and is separate from deployed profiles.

### 15.2 Deployment Requirements

- Docker Engine 29.10.1 and Docker Compose 5.8.1 shall provide a complete local stack.
- Kubernetes 1.37.3 manifests or Helm 4.3.2 charts shall be used for staging and production.
- Kustomize 5.8.3 shall be used for environment-specific overlays.
- Containers shall run as non-root users and shall not contain secrets.
- MySQL and Redis deployments shall use persistent storage.
- TLS certificates shall be managed explicitly or through an approved certificate controller.
- CI/CD shall run migrations in a controlled, versioned step before application rollout.
- Rollback shall restore application compatibility; database changes shall be backward compatible or require a documented migration rollback plan.

---

## 16. Technology Constraints

| Layer | Approved baseline |
|---|---|
| Backend | Java 25 LTS, Spring Boot 4.2.0, Spring Cloud 2026.0.0 |
| API gateway | Spring Cloud Gateway |
| Discovery/config | Eureka or Consul; Spring Cloud Config with Git backend |
| Database | MySQL 9.7.4 LTS |
| Migration | Flyway 13.13.0 |
| Cache | Redis 8.12.1 |
| Messaging | Kafka 4.4.0 |
| Build | Maven 3.10.2 or Maven Wrapper 3.10.2 |
| Frontend | React 19.3.1, Bootstrap 5.3.9, Vite 8.4.1, TypeScript 7.0.2 |
| Containers | Docker Engine 29.10.1, Docker Compose 5.8.1 |
| Orchestration | Kubernetes 1.37.3, Helm 4.3.2, Kustomize 5.8.3 |
| CI/CD | GitHub Actions or equivalent with security gates |

Exact patch/minor versions shall be locked in dependency manifests and reviewed before deployment.

---

## 17. Quality and Verification

### 17.1 Required Verification

- Unit and focused integration tests for authentication, cart, checkout, payment idempotency, and state transitions
- Contract tests for REST and event schemas
- Migration validation against an empty database and prior migration versions
- Security checks for OWASP Top 10 risks
- Dependency vulnerability scanning
- Container image scanning
- Secret and sensitive-data scanning
- End-to-end MVP acceptance test

### 17.2 Definition of Done

A requirement is done only when:
1. Implementation is complete and peer reviewed.
2. Relevant automated checks pass.
3. Security-sensitive behavior is explicitly tested.
4. API/configuration documentation is updated.
5. Operational metrics and health checks are included where applicable.
6. No known critical or high-severity vulnerability remains in the change.

---

## 18. MVP Acceptance Criteria

| ID | Acceptance criterion |
|---|---|
| MVP-001 | A user can register, verify the account through the notification adapter, log in, refresh, and log out. |
| MVP-002 | An unauthenticated caller cannot access protected user or admin operations. |
| MVP-003 | Product, category, and variant operations can be completed by an administrator. |
| MVP-004 | Customers can search, filter, sort, and paginate the catalog. |
| MVP-005 | An authenticated customer can add, update, remove, and recover a persisted cart. |
| MVP-006 | Checkout validates stock and address, reserves inventory, creates one order, and initiates one mock payment. |
| MVP-007 | Repeating the checkout request with the same idempotency key does not create duplicate orders or reservations. |
| MVP-008 | A customer can view own order history and an administrator can view and update orders. |
| MVP-009 | Cancelled and failed-payment orders release inventory according to the configured compensation flow. |
| MVP-010 | All required Flyway migrations apply successfully and repeat safely on a clean database. |
| MVP-011 | Docker Compose starts MySQL, Redis, Kafka where enabled, required infrastructure, and MVP services. |
| MVP-012 | Health readiness and liveness endpoints pass for every required service. |
| MVP-013 | API responses contain request IDs and required security headers. |
| MVP-014 | Logs mask passwords, refresh tokens, provider secrets, and payment credentials. |
| MVP-015 | The MVP end-to-end journey passes on desktop and mobile viewports. |
| MVP-016 | Public registration always receives `ROLE_USER`; attempts to provide staff roles or permissions are ignored or rejected. |
| MVP-017 | A role change is auditable, revokes refresh sessions, and cannot be performed by an unauthorized user or through public registration. |

---

## 19. Traceability and Change Control

Any change to scope, security, data ownership, API contracts, or event schemas shall update this document and the system design document before implementation.

Requirements marked with IDs shall not be considered complete without a corresponding test or documented manual verification.
