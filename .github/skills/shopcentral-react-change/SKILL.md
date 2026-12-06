---
name: shopcentral-react-change
description: Plan or implement ShopCentral's future React and TypeScript storefront/admin UI against the API Gateway. Use for frontend requirements, components, forms, routing, accessibility, and browser tests.
---
# ShopCentral React Change

## Before implementation

1. Inspect the repository for `frontend/storefront`, `package.json`, lockfiles, scripts, existing components, and tests. The frontend is planned and may not exist yet.
2. If no frontend project exists, determine whether the user asked for initial scaffolding. Do not install packages or create a new frontend architecture for a feature-only request without resolving that scope.
3. Consult [System Design](../../../docs/architecture/SYSTEM-DESIGN.md), [Frontend Flows and API Guide](../../../docs/architecture/FRONTEND-FLOWS-AND-API-GUIDE.md), and the related service OpenAPI contract.

## Implementation workflow

1. Define the user-visible flow, loading/empty/error states, and API contract before building components.
2. Call backend APIs only through the configured API Gateway. Keep API base URLs environment-configurable; never call internal service ports from the browser.
3. Use typed contracts and handle service-specific response/error envelopes. Keep API access and domain behavior separate from presentational components.
4. Use semantic HTML, accessible names, keyboard interaction, visible focus, responsive layout, and clear validation feedback.
5. Treat UI role/permission checks as presentation only. The backend remains authoritative for access control and resource ownership.
6. Authentication persistence is unresolved in the project documentation. Do not store access/refresh tokens in `localStorage` or choose a persistent session strategy without an explicit approved decision. Flag the decision if it blocks the requested flow.
7. Add focused tests with the existing frontend test stack. Do not claim browser-level or E2E behavior unless an appropriate test was actually run.
8. Report scope, files, tests, and any unresolved backend/session decisions.

## Constraints

- Follow the actual installed React/TypeScript/tooling versions and repository conventions; do not blindly copy a target version from architecture documentation.
- Do not include production PII, credentials, or payment data in fixtures, screenshots, logs, or browser storage.
- Do not add a state-management, routing, styling, or API-client library unless the existing stack and requirements justify it.
