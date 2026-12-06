---
name: shopcentral-security-review
description: Review ShopCentral code, architecture, and tests for security defects, missing controls, and unverified assumptions. Use for defensive security review requests scoped to this repository.
---
# ShopCentral Security Review

## Scope and evidence

1. Start with [Security Threat Model](../../../docs/architecture/SECURITY-THREAT-MODEL.md), [Security Gap Assessment](../../../docs/architecture/SECURITY-GAP-ASSESSMENT.md), [System Design](../../../docs/architecture/SYSTEM-DESIGN.md), and relevant service code/tests.
2. Bound the review to the files, service, and trust boundaries in the user's request. Inspect callers and tests where needed.
3. Separate:
   - **Confirmed finding:** code or configuration demonstrates the weakness.
   - **Potential/design gap:** the design lacks a required decision or implementation detail.
   - **Unverified control:** documentation says a control should exist, but the reviewed evidence does not establish it.
4. Do not infer safety from a passing unit test or a documentation checklist.

## ShopCentral review areas

- Authentication, JWT issuer/audience/algorithm/key lifecycle, refresh-token rotation/revocation, account recovery, and admin MFA.
- Service-side authorization, object ownership, role assignment, privilege boundaries, and state transitions.
- Gateway bypass, internal service authentication, forwarded-header trust, CORS/CSRF, request limits, and rate-limit failure behavior.
- SQL/input validation, mass assignment, SSRF/outbound calls, unsafe redirects, and sensitive error handling.
- Payment webhook verification/replay, provider idempotency, reconciliation, refund separation of duties, and payment-data minimization.
- Config Server/secret handling, Actuator exposure, database least privilege, Redis/Kafka ACLs and failure behavior.
- Logs/traces/metrics, PII retention/deletion, backups, CI/CD permissions, dependencies, containers, and deployment boundaries.
- Swagger Service authentication, private ingress, upstream target allow-listing, and exposure of internal API metadata.

## Output

Return concise findings ordered by severity. For each finding include:

- Severity and confidence.
- File and line, endpoint, or documented trust boundary.
- Concrete evidence and realistic impact.
- Recommended fix and a regression test or verification step.

State the review scope, what was not inspected, and any control that could not be verified. If no confirmed issues are found, say so without implying the system is secure.

## Safety boundaries

This is a repository-scoped defensive review. Do not probe third-party or deployed systems, retrieve or expose secrets, generate exploit chains, or modify files. Report only what the inspected evidence supports.
