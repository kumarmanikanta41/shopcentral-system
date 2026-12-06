---
name: shopcentral-backend-change
description: Implement a focused ShopCentral backend feature or bug fix across its API, service logic, authorization, persistence, migration, and tests. Use for Java/Spring backend changes.
---
# ShopCentral Backend Change

## Workflow

1. Clarify the requested behavior and acceptance criteria. Identify the owning service and relevant requirements/API documentation.
2. Trace the existing path end to end: Gateway route if public, controller, authentication/authorization, service logic, repository/schema, callers, and tests. Do not assume all documented target components are running.
3. Keep the change within the owning service. Preserve established DTO, validation, response/error, request-ID, transaction, and configuration patterns.
4. For data changes, inspect the latest Flyway migrations and add a new forward-only migration under `backend/database-migration/`. Use the correct `shopcentral_*` schema and indexes/constraints. Do not edit an applied migration or create cross-service foreign keys.
5. Enforce service-side permission, ownership, and state-transition rules. Treat every client field as untrusted; derive identity from the authenticated principal.
6. Add focused tests for the changed behavior and important negative/error cases. For cross-service or asynchronous behavior, cover timeouts/duplicates/failure semantics where applicable.
7. Run the smallest relevant test command. Use `mvn -B --no-transfer-progress -f backend\pom.xml test` for the full backend suite when the change affects shared behavior or multiple services.
8. Update directly related docs, distinguishing implementation from design intent.
9. Report files changed, behavior, tests actually run, and anything not verified.

## Safety boundaries

- Never put credentials or real personal/payment data in code, fixtures, logs, docs, or examples.
- Do not connect to a shared database or environment, apply migrations, seed data, start external provider flows, or make deployment changes without explicit approval.
- Do not add Redis, Kafka, service discovery, a cache service, or new libraries just because the design mentions them. Confirm the requirement and existing runtime support.
- Do not hide errors behind broad catches, empty success values, or silent fallbacks.
