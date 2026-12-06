# ShopCentral Technology Stack: Gaps and Options

**Review date:** 2026-12-06

## Purpose and current opinion

ShopCentral is a strong portfolio foundation: it has recognizable service boundaries, service-owned schemas, a Gateway, centralized configuration, migrations, role/permission modeling, a single on-demand API explorer, and documented customer/admin flows. That gives you a credible application to learn from and extend.

The next step is not to add technologies for their own sake. The most compelling demonstration of senior-level microservice skills will be to make the current journeys observable, secure, resilient, deployable, and repeatably testable, then explain the trade-offs. The system design describes several technologies as targets; the final test report says live Config Client startup and full end-to-end flows still need verification. Treat the status below as a documentation-and-test-evidence assessment, not proof that a technology is absent from every source file.

## Current baseline versus gaps

| Area | Current evidence/status | Gap to close | Suggested direction |
|---|---|---|---|
| Java and Spring | Maven reactor targets Java 25, Spring Boot 4.2.0, and Spring Cloud 2026.0.0. Automated tests pass. | Verify compatibility and support status as a coherent release set; do not equate "latest" with "supported in production." | Pin versions centrally, verify the official Spring compatibility matrix, build with the intended JDK in CI, and test upgrades as a planned change. |
| API edge | Gateway, public API services, and one authenticated Swagger Service are implemented. Selected live Gateway flows were tested before Config Server client wiring. | A complete post-Config-Server run and deployment behavior are not yet demonstrated. | Verify startup order, routes, auth, timeouts, health/readiness, and failure behavior with a repeatable integration environment. |
| Configuration and secrets | Config Server has profile-specific classpath configuration and authenticated clients in design/tests. Runtime client startup remains unverified. | A classpath repository is not a production secret manager; environment bootstrap and rotation need an operational proof. | Keep non-secret defaults in config; use a cloud secret manager or Vault for credentials and signing keys, with rotation and access audit. Validate each profile at runtime. |
| Relational data | Flyway migrations cover six service-owned schemas; the local database used for prior testing was MySQL 8.0.37. The system-design baseline says MySQL 9.7.4. | Documentation/runtime version mismatch; migration upgrade, rollback/forward-fix, backup, restore, and service-specific DB grants need repeatable evidence. | Choose and pin one supported MySQL version for local/CI/prod compatibility. Use disposable MySQL integration tests, least-privilege accounts, encrypted backups, and tested restore procedures. |
| Distributed cache | Redis is an architectural target for product data, carts, and Gateway rate limits; the design explicitly rejects a cache microservice. | Cache behavior, ACL/key isolation, invalidation, outage policy, and data recovery are not verified end to end. | Add Redis only where measured needs justify it. Implement service-owned cache-aside semantics, bounded TTLs, isolated ACLs, metrics, and tests for stale data and Redis outages. |
| Messaging and event contracts | Kafka and notification/event flows are design targets. | Broker deployment, topic ACLs, event schema/version policy, replay/DLQ handling, and reliable database-to-event publication need implementation and tests. | Implement one business event at a time; use transactional outbox/inbox, idempotent consumers, bounded retries and DLQs. Add a schema registry (for example, Apicurio or a compatible managed option) if multiple producers/consumers need governed evolution. |
| Service discovery | Discovery is in the target design; it is not established by the current verified runtime evidence. | Do not add a registry if the chosen deployment platform already provides reliable service DNS. | Pick one: platform-native service discovery for Kubernetes, or a registry only where it solves a real non-Kubernetes use case. Avoid two competing discovery systems. |
| Resilience | The design mentions circuit breakers and bounded timeouts. | Demonstrate consistent connect/read deadlines, retry safety, bulkheads, fallbacks, and graceful degradation across synchronous calls. | Use Spring Cloud Circuit Breaker/Resilience4j selectively. Retry only idempotent operations, with budgets, backoff, jitter, and observable failure states. |
| Observability | Actuator and Micrometer/Prometheus/OpenTelemetry-compatible signals are described as the target. | No full traces/metrics/logs/alerts journey is evidenced in the test report. | Instrument traces with OpenTelemetry; use Prometheus-compatible metrics, a dashboard/alert layer, and centralized structured logs. Propagate trace/request IDs across Gateway, services, and events without recording secrets or PII. |
| Deployment platform | A local Compose file and a migration Dockerfile exist. Kubernetes/Helm/Kustomize are documented targets. | Repeatable CI build, immutable images, environment overlays, rollout/rollback, infrastructure-as-code, and cluster policy are not evidenced. | Start with CI and secure container images. Add Helm or Kustomize and Terraform/OpenTofu only when there is a real target environment. Deploy the migration job separately from long-running services. |
| CI/CD and supply chain | A Maven reactor and tests exist. | No verified CI quality/security gates or artifact provenance are shown in the final report. | Add CI for formatting/tests, migration validation, dependency and secret scanning, SBOM generation, container scanning, and immutable image publishing. Restrict workflow permissions and protect deployment environments. |
| Identity integration | A custom Auth Service, JWT, refresh-token flows, and application RBAC are implemented/design targets. | Production federation, admin MFA, secure recovery, key rotation, and complete session lifecycle evidence remain. | Keep the custom service for learning, but implement OIDC Authorization Code + PKCE and federation with an IdP such as Keycloak as a separate exercise. Compare build-versus-buy and do not weaken service-side authorization. |
| Payment integrations | Mock signed webhooks and local payment test flows exist. | A real provider sandbox, reconciliation, ambiguous outcomes, refund completion, and production credential handling are unverified. | Build a provider adapter with sandbox credentials, idempotent provider requests, webhook signature/replay tests, reconciliation, and no card-data storage. |
| Frontend | React/TypeScript is a target; backend work is the current focus. | No complete customer/admin client is evidenced. | Build the storefront and admin workflows after backend contracts and identity/session decisions are stable. Add browser-level end-to-end tests through the Gateway. |
| Product media and search | Not a required current runtime component in the verified report. | Product image storage and advanced catalog search are not described as working platform integrations. | If needed, use private object storage plus CDN/signed upload policy for media. Add OpenSearch only if search requirements outgrow indexed MySQL queries; avoid it as a default dependency. |
| Testing | 73 Maven tests pass across 13 reactor projects; the report records selected prior live flows. | Full current-bootstrap E2E, disposable-MySQL suite, contract tests, concurrency/load tests, DAST, and failure/chaos tests are not established by that count. | Expand by risk: live Gateway-to-MySQL flows, contract checks, auth-negative tests, checkout concurrency/idempotency, load baselines, and controlled dependency-failure tests. |

## Recommended implementation order

1. Reproduce the current baseline from a clean checkout: Config Server, migrations, services, Gateway, and test fixtures. Record exact JDK/database versions and runtime profiles.
2. Close correctness and verification gaps before adding infrastructure: full end-to-end tests after Config Server wiring, disposable MySQL migration tests, and exact fixture assertions.
3. Add CI and a deployable container workflow, including secret/dependency/image checks and immutable artifacts.
4. Add end-to-end observability and resilience around the existing synchronous flows.
5. Introduce Kafka/outbox/inbox and Redis only through concrete user stories with measurable acceptance criteria.
6. Deploy to one cloud or local Kubernetes target with least privilege, secret management, network policy, and rollback.
7. Implement the frontend and external integrations once the backend contracts and security decisions are stable.

## Avoid technology collection

- Do not add a cache microservice; Redis is infrastructure and cache semantics belong to each data-owning service.
- Do not add Kafka, Redis, Kubernetes, a service registry, a schema registry, a search engine, and a service mesh all at once.
- Do not split services further until independent ownership, scaling, or release requirements justify the operational cost.
- Do not introduce CQRS, event sourcing, or a service mesh merely to list them on a resume. Demonstrate the problem, alternatives, operational cost, and measured outcome.
- Keep the working dependency versions pinned and upgrade them through compatibility tests rather than floating to "latest."

## Status references

- [System Design](SYSTEM-DESIGN.md) describes the target architecture and explicitly distinguishes some design targets from implemented components.
- [Final Test Report](../testing/FINAL-TEST-REPORT.md) records the current automated test count, prior live-flow evidence, and outstanding runtime verification.
- [Testing Strategy](../testing/TESTING-STRATEGY.md) lists the evidence needed to graduate from unit tests to service and end-to-end confidence.
