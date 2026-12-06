---
applyTo: 'backend/**'
---
# Backend Instructions

- Follow the existing Maven module and package structure. Check the owning service's `pom.xml`, application configuration, controller/service/repository patterns, security configuration, and tests before adding code.
- The documented baseline is Java 25, Spring Boot 4.2.0, and Spring Cloud 2026.0.0. Confirm the repository's actual dependency management and official compatibility before changing versions.
- Keep controllers focused on HTTP mapping and validation, business rules in services, and persistence in the owning repository. Use typed request/response DTOs; do not bind persistence entities directly to public input.
- Preserve the API's existing path, response/error envelope, request ID, pagination, and validation conventions. Do not add a Gateway route for internal endpoints or expose service ports to the browser.
- Enforce permissions and ownership at each service boundary. Derive the principal/owner from validated authentication, never from a caller-controlled owner field. Deny by default.
- For cross-service HTTP calls, reuse established clients/configuration and bounded timeouts. Retry only operations proven idempotent; avoid silent fallbacks and broad exception swallowing.
- Keep transactions and database constraints aligned. Use schema-specific Flyway migrations for DDL, service-owned data, indexes, and constraints. Never change an already-applied migration or use a runtime DB identity for DDL.
- For event-driven changes, inspect existing event contracts and consumer behavior first. Preserve idempotency, versioning, bounded retry, and failure visibility; do not imply Kafka is available unless configured and tested.
- Add targeted tests for success, validation/failure, authorization/ownership, and idempotency or state transitions as applicable. Prefer existing test frameworks and fixtures.
- Do not call a live provider, shared database, QA/UAT/production endpoint, or migration runner without explicit user authorization.
