---
applyTo: 'frontend/**'
---
# Planned React Frontend Instructions

The storefront is planned, but the repository currently documents backend work as the active focus. Before implementing frontend code, inspect the current tree and package manifests. Do not assume a scaffold, router, component library, test runner, or lint configuration exists.

- Use the approved project baseline in [System Design](../../docs/architecture/SYSTEM-DESIGN.md) only after confirming the actual package versions and compatibility. Keep package versions and lockfiles consistent; do not install dependencies unless the requested work needs them.
- Use the API Gateway as the only browser API base. Keep base URLs environment-configurable and never call internal service ports directly from the browser.
- Use typed request/response contracts and the service-specific response/error envelopes. Handle loading, empty, validation, unauthorized, forbidden, conflict, and server-error states explicitly.
- Treat client-side role/permission checks as UI affordances only. Backend services remain authoritative for authentication, permission, ownership, and workflow transitions.
- Authentication storage is an unresolved architecture decision: current backend docs say tokens are returned in JSON and production cookie/session behavior is not established. Do not store credentials in `localStorage` or implement a persistent session model without an explicit decision; flag the decision when it blocks work.
- Use semantic HTML, accessible labels, keyboard navigation, visible focus, sufficient contrast, and responsive layouts. Avoid inaccessible custom controls.
- Keep components cohesive and separate presentation from API access and domain logic. Reuse existing patterns rather than creating a generic framework prematurely.
- Add focused component/interaction tests using the repository's actual test stack. Do not claim browser or end-to-end coverage unless those tests were run.
- Do not put real customer, payment, secret, or production data in fixtures, screenshots, logs, or browser storage.
