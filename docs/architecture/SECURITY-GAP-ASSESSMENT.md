# ShopCentral Security Gap Assessment

**Review date:** 2026-12-06  
**Review type:** Architecture, documentation, and available test-evidence review

## 1. Scope and interpretation

The existing [Security Threat Model](SECURITY-THREAT-MODEL.md) has a broad risk register and useful defensive controls. This companion document identifies security areas that need sharper implementation criteria, project-specific verification, or operational ownership. It is not a source-code penetration test, does not claim that a vulnerability was exploited, and cannot prove that a control is absent solely because its runtime behavior was not demonstrated.

The [Final Test Report](../testing/FINAL-TEST-REPORT.md) records 73 passing Maven tests, prior live MySQL/Gateway flows, and important limits: Config Client startup and full flows after Config Server wiring are not verified; live production-like profiles, load/security audits, and several business flows are also unverified. Treat those as evidence gaps, not as evidence of a breach.

### Risk priority

- **P0 - Before any internet-facing or real-customer deployment:** identity, authorization, secrets, internal trust, payment boundary, and operational protections must be implemented and verified.
- **P1 - Before production scale or sensitive operations:** observability, recovery, supply chain, and abuse controls must have tested owners and runbooks.
- **P2 - Conditional/future:** implement when the product introduces the relevant feature or trust boundary.

## 2. Priority gap register

| Priority | Gap / corner case | Why it matters here | Required control and verification evidence |
|---|---|---|---|
| P0 | Production profile startup and secret delivery are not proven end to end | Config Server clients and the Swagger Service have automated tests, but live profile startup remains unverified. Classpath configuration is not a secret manager. | Start every service using a clean QA-like profile with secrets injected from an approved secret store. Verify unauthenticated config requests fail, secret values are never returned or logged, access is audited, and rotation works without committing secrets. |
| P0 | Gateway bypass and service-to-service identity | The Gateway is the browser entry point, but internal calls are direct by design. A private subnet alone does not establish caller identity. | Require authenticated service identities for internal APIs (mTLS/workload identity or short-lived service tokens), restrict network paths, and reject spoofed identity/forwarded headers. Prove a direct unauthorized service call is denied. |
| P0 | JWT key lifecycle and validation contract | A valid signature alone is not enough; issuer, audience, algorithm, expiry, key selection, and rotation errors can create cross-service trust gaps. | Pin accepted algorithms; validate issuer/audience/expiry/not-before; rotate signing keys with `kid` overlap; protect private keys in a secret manager/KMS; test wrong issuer/audience, retired key, algorithm mismatch, clock skew, and key rollover. |
| P0 | Complete session lifecycle and account recovery | Refresh rotation and revocation are in the design, but live refresh/logout/password-reset paths are listed as unverified. Recovery is a high-value account-takeover path. | Test single-use refresh rotation, reuse-family revocation, logout, password change/reset, account disablement, session listing/revocation, email verification, generic responses, abuse limits, and notification of sensitive changes. |
| P0 | Authorization consistency across resource and state transitions | A Gateway route or role claim cannot replace object ownership and business-state checks. A small number of tested routes does not establish coverage for all endpoints. | Maintain an endpoint-to-permission matrix. Add negative tests for cross-user IDs, admin-only operations, inactive/unassignable roles, stale privileges, tenant/seller boundaries if introduced, and illegal order/payment transitions. Deny by default in each owning service. |
| P0 | Cookie, CSRF, CORS, and browser session design | The frontend guide says the implementation returns tokens in JSON and production cookie/session strategy is unresolved. XSS/CSRF trade-offs change based on where tokens are stored. | Decide the production browser model before UI launch. Prefer Secure/HttpOnly/SameSite cookies with CSRF defenses where cookie auth is used; narrowly scope CORS, validate Origin on state changes, and use CSP. Test cross-origin and CSRF cases in a browser. |
| P0 | Swagger Service exposure and upstream spec fetching | The Swagger UI is intentionally on-demand and authenticated, but exposing it in QA/UAT/prod can reveal internal API structure. Its server-side spec fetches create an outbound trust boundary. | Keep it stopped by default, private/VPN-only, TLS-protected, strongly credentialed, rate-limited, and separately audited. Allow only configured service URLs; reject arbitrary URL overrides and redirects to private/metadata addresses. Test DNS/redirect edge cases and ensure the UI cannot fetch arbitrary resources. |
| P0 | Payment provider boundary is mock-only in verified flows | A mock HMAC webhook proves local behavior, not a provider's signing, key rotation, retry, event ordering, or ambiguous transaction outcomes. Refund approval/completion was not exercised. | Before live payments, verify the actual provider signature scheme over raw bytes, timestamp/replay window, key rotation, account/merchant binding, event dedupe, legal state transitions, idempotent create/refund, timeout reconciliation, and same-actor approval prohibition. Keep raw card data out of the system. |
| P0 | Rate limits and abuse budgets by operation | Login, registration, password reset, checkout, search, webhook, and refund operations have different resource and fraud costs. A generic IP limit can be bypassed or harm shared networks. | Apply layered per-IP, account, token, and operation quotas; bound request size, concurrency, pagination, and cost-heavy filters. Document fail-open/fail-closed behavior when Redis or the limiter is unavailable; test distributed clients and trusted-proxy spoofing. |
| P0 | Actuator, Config, and internal operational endpoints | Health/config/metrics/debug endpoints may expose environment detail or create control surfaces if broad route rules are used. | Use explicit endpoint allow-lists; keep readiness/liveness minimal and public only where required. Restrict metrics, config, env, heap/thread dumps, and admin operations to authenticated private networks. Add tests for every actuator route through both Gateway and direct service paths. |
| P1 | Data lifecycle, privacy, and deletion | The model contains profiles, addresses, order/payment history, logs, backups, and fixtures; retention and deletion behavior are not a complete technical policy. | Classify data; define retention, account closure/anonymization, lawful order retention, export/access workflow, backup expiry, and deletion propagation across services/events. Test that logs, traces, and test data do not defeat deletion or expose PII. |
| P1 | Database encryption, privilege separation, and recovery | The report verifies migrations against native MySQL, not prod-grade encryption, grants, backup protection, or restore. | Use TLS to DB, encryption at rest and for backups, per-service schema grants, a separate short-lived migration identity, audited admin access, and tested restore. Ensure no runtime service uses root/DDL permissions. |
| P1 | Sensitive data in logs, traces, metrics, errors, and Swagger specs | Tokens, addresses, email, payment references, SQL parameters, and internal route names can leak through operational tooling. | Use allow-listed structured fields, centralized redaction, no PII/high-cardinality labels, retention/access controls, and automated canary-secret/PII scans. Verify exception and tracing instrumentation behavior, not only happy-path logs. |
| P1 | Supply-chain and CI identity | Source/dependency/container scanning is described in the threat model but not evidenced as an enforced pipeline. CI credentials can publish trusted malicious artifacts. | Require lockfiles/pinned dependencies, SCA/SAST/secret/container scans, SBOMs, artifact provenance/signing, protected environments, pinned workflow actions, least-privilege tokens, and separation between build and deploy identities. Test that a failed security gate blocks publication. |
| P1 | Kafka producer/consumer authorization, poison messages, and replay | Kafka is a design target. When introduced, duplicate or replayed events can mutate orders or create notifications/payment side effects. | Enforce TLS and per-topic ACLs, validate schema and size, use event IDs and idempotent inbox processing, bound retries, quarantine DLQ messages, and require audited replay authorization. Test duplicate, reordered, malformed, old-version, and poison events. |
| P1 | Redis key isolation, cache poisoning, and outage semantics | Redis is a target for different trust domains (cart, product, rate limits). Shared infrastructure must not become shared authorization/data access. | Use private TLS, per-service ACLs and key patterns, versioned keys, owner-scoped cart access, safe serialization, bounded TTLs, and defined outage behavior. Test cross-namespace denial, stale invalidation, cache stampede, and rebuild from durable state. |
| P1 | Backup, disaster recovery, and security incident readiness | Availability and integrity depend on recovery, not only prevention. A backup that cannot be restored or is compromised is not a control. | Encrypt and access-control backups; define RPO/RTO; test restore and key recovery; retain immutable audit evidence; exercise credential compromise, ransomware, provider outage, and data-exposure response. |
| P1 | Container and cluster runtime boundaries | Kubernetes is a target in the design; non-root containers alone do not address cluster privilege, metadata, or east-west access. | Apply Pod Security standards, non-root/read-only containers, dropped capabilities, seccomp, resource limits, namespace/RBAC separation, network policies, restricted egress, workload identity, admission policy, and image-signature verification. Verify with a deployed test, not only manifest review. |
| P2 | Product image upload and content delivery | Product images are part of the future product experience, but an upload pipeline is not evidenced. | If uploads are introduced: use signed, short-lived upload URLs; strict size/type checks; content sniffing; malware scanning; image re-encoding; private quarantine; safe serving domain; and no user-controlled server-side fetch. |
| P2 | Multi-seller/tenant isolation | Current requirements describe customer/admin actors rather than a multi-tenant marketplace. Adding sellers later changes every authorization and data-access boundary. | If sellers/tenants are added, include tenant identity in authorization and unique constraints, scope every query/cache key/event/export, test cross-tenant denial, and define platform-admin break-glass access before launch. |
| P2 | Search index and analytics data copies | Search/analytics infrastructure is optional today, but future replicas can retain data beyond the source record and bypass source authorization. | If introduced, define data minimization, index ACLs, tenant/owner filters, deletion propagation, freshness, encryption, and rebuild procedures. Treat projections as sensitive copies, not harmless caches. |

## 3. ShopCentral-specific launch blockers and evidence gaps

These are not confirmed vulnerabilities; they are items that must be resolved or explicitly accepted before claiming production readiness:

1. The final report says Config Server runtime startup and full service flows after remote configuration wiring remain unverified.
2. The Swagger Service has passing integration tests but has not been live-tested against the real Config Server or QA/UAT/production Gateway targets.
3. The tested payment provider is a local mock. Refund approval/provider completion and reconciliation were not exercised.
4. Live registration, refresh rotation/logout, account/role administration, inventory administration, checkout concurrency, and notification delivery are listed as unverified.
5. Existing tests are not equivalent to a full real-MySQL cross-service suite, load test, DAST, or penetration test.
6. Production ingress, TLS/mTLS, secret manager, DB grants, cache/broker ACLs, cluster controls, alerting, and restore are architecture expectations, not proven deployment evidence in the report.

## 4. Practical verification backlog

### First: before any external QA/UAT access

- [ ] Run the complete stack with a non-local profile and secrets from the intended secret source.
- [ ] Prove direct service access is blocked or authenticated, and forwarded identity headers cannot be spoofed.
- [ ] Test auth/session lifecycle and authorization-negative cases for all public/admin routes.
- [ ] Verify endpoint-level limits, body/pagination bounds, CORS, CSRF policy, and security headers.
- [ ] Keep Swagger on private ingress; test arbitrary URL, redirect, and upstream failure handling.
- [ ] Scan source, dependencies, secrets, and container images in CI; ensure failures block release.

### Second: before real payment or customer data

- [ ] Complete provider sandbox signatures, replay/order, idempotency, reconciliation, and refund policy tests.
- [ ] Verify DB least privilege, encryption, audit, backup restore, and data retention/deletion.
- [ ] Establish logs/traces redaction and security alerts for auth, role, refund, and webhook events.
- [ ] Exercise incident response, key rotation, and recovery with named owners.

### Third: before production scale

- [ ] Enforce broker/cache identities, ACLs, replay/DLQ controls, and failure behavior.
- [ ] Deploy with cluster security, network segmentation, workload identity, and artifact verification.
- [ ] Run threat-informed DAST/penetration testing and remediate critical/high findings.
- [ ] Test load, dependency failures, disaster recovery, RTO/RPO, and operational cost.

## 5. How to use this document

For each unchecked item, create a tracked issue with an owner, priority, acceptance criteria, test evidence, and deployment scope. Revisit this assessment whenever a new external integration, data category, trust boundary, or privileged workflow is introduced. Use the existing [Security Threat Model](SECURITY-THREAT-MODEL.md) for general threat scenarios and response controls; use this gap assessment to track what ShopCentral still needs to demonstrate.
