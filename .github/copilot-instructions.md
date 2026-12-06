# ShopCentral Copilot Instructions

## Project context

ShopCentral is a Java/Spring microservice backend and a planned React storefront in one repository. The backend is the active focus; the frontend is not yet scaffolded. Read [System Design](../docs/architecture/SYSTEM-DESIGN.md), [Frontend Flows and API Guide](../docs/architecture/FRONTEND-FLOWS-AND-API-GUIDE.md), [Testing Strategy](../docs/testing/TESTING-STRATEGY.md), and the [Final Test Report](../docs/testing/FINAL-TEST-REPORT.md) when relevant.

Key locations:

- `backend/pom.xml`: Maven reactor and centrally managed Java/Spring versions.
- `backend/services/`: independently deployable services, including Config, Swagger, Gateway, Auth, User, Product, Cart, Order, Payment, and Notification.
- `backend/database-migration/`: Flyway migrations for the `shopcentral_*` schemas.
- `backend/sample-data/`: deterministic local test-data utility.
- `backend/local/`: local environment documentation and Compose infrastructure.
- `docs/architecture/`: system design, actor flows, permissions, and security.
- `frontend/storefront/`: planned React application location; inspect the actual tree before assuming it exists.

## Repository-wide rules

- Make a precise change that solves the requested problem; do not broaden scope or add technology without a clear requirement.
- Read the existing implementation, its tests, and directly relevant docs before editing. Reuse local patterns and types.
- Keep each service responsible for its own data and schema. Use the Gateway for browser API calls; do not have browser code call internal service ports. Internal service calls remain direct where designed and still require service-side authentication/authorization.
- Enforce authentication, permission, ownership, validation, and business-state checks in the service that owns the resource. UI visibility and Gateway checks do not replace service authorization.
- Put schema changes in versioned Flyway migrations. Do not add cross-service foreign keys or edit an already-applied migration; use a new forward migration.
- Use Config Server/profile configuration for service settings. Never commit credentials, tokens, private keys, `.env` files, or real personal/payment data. Do not put secrets in logs, examples, tests, or generated documentation.
- The single on-demand Swagger Service is the only Swagger UI entry point. Keep individual API Swagger UIs disabled and raw OpenAPI endpoints private.
- Redis, Kafka, discovery, production providers, and Kubernetes are not automatically assumed to be implemented just because they appear in target architecture documents. Verify the current code/config and tests before relying on them.
- Do not add a cache microservice. Cache semantics belong in the data-owning service; Redis is infrastructure.
- Distinguish implemented and tested behavior from design targets and unverified assumptions in code comments and documentation.

## Validation

- For backend changes, select the narrowest existing relevant tests first. The full backend test command from the repository root is:

  ```powershell
  mvn -B --no-transfer-progress -f backend\pom.xml test
  ```

- Run the full suite when changes span services, shared security/configuration, migrations, or cross-service behavior. Do not claim a previous test run validates new edits.
- Documentation-only edits do not require a build unless a documentation check exists.
- Do not start services, call external environments, connect to MySQL, load fixtures, or run Flyway against a non-disposable database unless the user asks.
- Report the exact checks run, failures, and important checks not run. Passing unit tests do not establish end-to-end or production readiness.

## Frontend guardrails

- Treat React/TypeScript as the planned frontend baseline, not proof that a frontend project currently exists. Inspect for an existing manifest and conventions before scaffolding or installing anything.
- Browser requests must target the API Gateway. Do not create direct browser-to-service calls.
- The production browser session/token-storage decision is not settled in the current docs. Do not introduce persistent token storage or claim cookie-based security without confirming the approved design.
- Keep authorization enforcement server-side; frontend role/permission checks are presentation only.
- Follow accessible semantic HTML, keyboard support, responsive behavior, and existing design conventions. Add focused tests using the test stack actually present.

## Completion response

Summarize the behavior changed, link relevant files, state validation results honestly, and call out unresolved decisions or unverified behavior. Do not commit or push unless explicitly requested.
