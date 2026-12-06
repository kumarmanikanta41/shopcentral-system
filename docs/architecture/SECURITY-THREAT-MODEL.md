# ShopCentral Security Threat Model and Mitigations

## 1. Scope and approach

This is a defensive design checklist based on the refined ShopCentral requirements and the architecture in [SYSTEM-DESIGN.md](SYSTEM-DESIGN.md). It identifies plausible failure modes, impact, preventive controls, detection, and response. It is not a guarantee that the system is breach-proof; security requires implementation, testing, monitoring, and incident exercises.

For ShopCentral-specific implementation evidence, runtime gaps, and a prioritized verification backlog, see the companion [Security Gap Assessment](SECURITY-GAP-ASSESSMENT.md). That assessment is a design/evidence review, not a penetration test.

### Assets to protect

- Account identity, password hashes, refresh/reset/verification token hashes
- Customer profile, address, order history, and other personal data
- Product prices and inventory; order totals and lifecycle
- Provider transaction references, webhook verification keys, and refund state
- Database, Redis, Kafka, signing keys, service credentials, and deployment secrets
- Administrator sessions and privileged actions
- Availability and integrity of checkout, order, payment, and migration workflows

### Trust boundaries

1. Browser/untrusted network -> API Gateway
2. Gateway -> internal application services
3. Service -> another service over REST
4. Service -> Kafka producer/consumer and replay/DLQ paths
5. Application -> MySQL/Redis
6. Payment provider -> public webhook endpoint
7. CI/CD/operator -> image registry, config/secrets, migration job, production

## 2. Risk register

| Risk | Potential impact | Preventive controls | Detection and response |
|---|---|---|---|
| Credential stuffing, brute force, or password reuse | Account takeover, fraudulent checkout | Adaptive BCrypt hashing; rate limits per IP and normalized account; generic login errors; temporary lockout; breached-password checks; MFA for admins before production | Alert on failure spikes, unusual geographies/devices, lockout bursts; revoke sessions, reset credentials, notify affected users |
| Refresh-token theft, replay, or session fixation | Persistent account takeover after password change | Short-lived access token; high-entropy refresh token stored hashed; single-use rotation and family revocation on reuse; Secure/HttpOnly cookies; rotate session at login; revoke on logout/password reset/deactivation | Alert on token-family reuse and anomalous refresh; revoke family/account sessions and investigate endpoint/device |
| Broken object-level authorization (IDOR/BOLA) | Read/change another user's profile, cart, address, or order | Derive owner from principal; enforce ownership in service query and mutation; admin role separately checked; negative authorization tests for every resource endpoint | Audit ownership denials and unusual cross-account access; revoke compromised sessions and contain affected records |
| Privilege escalation or mass assignment | Customer grants self admin, changes account/payment/order state, or staff receives excessive permissions | DTO allow-lists; never bind role/status/owner fields from public input; deny-by-default permission checks in each owning service; enforce `roles.is_assignable` and an actor/target allow-list; keep public/admin role assignment unavailable in MVP; separation of duties for high-impact actions; audited role changes; least-privilege service identities | Alert on role/permission/account/order status mutations; revoke sessions and role grant, investigate actor, reverse where safe, review affected resources |
| CSRF or unsafe cookie handling | Authenticated victim is induced to submit state-changing requests | Secure HttpOnly cookies; explicit CSRF token checks for mutations; SameSite policy; Origin/Referer validation as defense-in-depth; narrow CORS | Monitor rejected origin/CSRF requests; revoke session and investigate if a mutation succeeded |
| XSS or unsafe rich content | Session abuse, account actions as victim, defacement | Contextual output encoding; sanitize any allowed rich text; restrictive CSP without unsafe-inline where feasible; avoid injecting HTML; validate image/content URLs | CSP violation reporting with privacy safeguards; remove malicious content, invalidate affected sessions, patch source |
| SQL injection and unsafe dynamic query construction | Data disclosure/modification or database compromise | Parameterized SQL/ORM bindings; allow-list dynamic sort/filter fields; least-privilege per-service database users; avoid raw SQL string concatenation | Database audit and anomalous query monitoring; isolate affected service, rotate credentials, assess data integrity |
| Checkout price tampering or negative/overflow values | Incorrect charges, revenue loss, corrupted totals | Recompute prices/tax/discount/shipping server-side; integer minor units with checked arithmetic; validate currency and quantity; DB check constraints; immutable order snapshots | Reconcile order totals to payment records; alert on mismatches and invalid amounts; suspend affected checkout path |
| Inventory race conditions or reservation abuse | Overselling, stock exhaustion, stuck inventory | Atomic reservation with locks/versioning; positive quantity constraints; idempotency; reservation expiry and cleanup; per-account/IP abuse limits | Alert on negative/inconsistent stock, reservation age/volume; reconcile and release stale reservations, throttle abusive clients |
| Payment webhook spoofing, replay, or event reordering | False paid orders, duplicate refunds, lost cancellation | Verify provider signature over raw body; validate timestamp and provider account; dedupe provider event ID; state-transition allow-list; idempotent provider requests; query provider on ambiguous outcome | Alert on invalid signatures, repeated events, state mismatch; quarantine event, reconcile against provider, freeze fulfillment/refunds if uncertain |
| Payment credential or sensitive payload leakage | Financial fraud, compliance exposure | Hosted/tokenized provider collection; never store raw card/account credentials; redact logs/traces; minimize provider response persistence; restrict access to transaction references | Secret/PII scans and DLP alerts; rotate provider keys, notify provider/security, follow incident and compliance process |
| Redis cache poisoning, cross-user cache leakage, or outage | Wrong product data, private data leakage, cart loss or denial | Service-owned versioned key namespaces; Redis ACL per service/key pattern; private network and TLS; cache only allow-listed response models; bounded TTL; persist cart mutations to MySQL before success; checkout reads authoritative price/stock from product-service | Monitor cross-namespace denials, hit-ratio anomalies, invalidation lag, evictions and outage metrics; disable affected cache path, invalidate keys, rebuild carts from MySQL and reconcile |
| Kafka spoofed, duplicated, reordered, or poisoned events | Incorrect order/notification state, data corruption | Broker ACLs and TLS; service-specific producer/consumer permissions; schema validation; event IDs and idempotent consumers; outbox/inbox; size limits; retry/DLQ quarantine | Alert on lag, DLQ growth, schema failures, unexpected producer; quarantine/replay after review and reconcile aggregates |
| SSRF or unsafe URL fetching | Access to cloud metadata/internal services or exfiltration | Avoid arbitrary URL fetches; allow-list provider hosts; egress restrictions; block private/link-local ranges; validate redirects and DNS resolution; no raw user-controlled webhook destinations | Monitor outbound DNS/HTTP anomalies; isolate service, revoke exposed credentials, patch and inspect logs |
| Denial of service/resource exhaustion | Storefront, login, or checkout unavailable | Per-IP/user/route limits; request/body limits; timeouts; bounded concurrency; pagination caps; circuit breakers; WAF/CDN protections; capacity/load tests | Alert on latency, saturation, queue growth, 429/5xx; apply rate controls, scale within budget, disable non-critical workloads |
| Secrets/configuration exposure | Database/payment/signing-key compromise | Secret manager; separate profile credentials; no secrets in Git/images/logs; short-lived workload identity; key rotation; production config review | Secret scanning and cloud audit alerts; immediately revoke/rotate, assess access logs, redeploy from clean artifacts |
| Over-privileged or exposed database accounts | Lateral movement, bulk data access, destructive DDL | Runtime account per service/schema with minimum DML; separate migration account; private DB network; TLS; no root runtime user; audited administrative access | Alert on DDL/unusual exports and login source; disable account, rotate credentials, restore from verified backup if needed |
| Unsafe or compromised schema migration | Data loss, privilege escalation, outage | Reviewed immutable migrations; expand/contract compatibility; no `clean` in higher environments; migration job separate from runtime; backup and restore test; explicit approvals | Stop rollout on migration failure; compare checksums/history; execute documented recovery/forward-fix, never edit applied migrations |
| Dependency, build, container, or CI/CD compromise | Malicious code deployed with production access | Lock dependency versions; trusted registries; vulnerability/SBOM/signature scanning; protected branches and workflow permissions; isolated build identity; signed immutable images | Alert on unexpected artifact/workflow changes; revoke CI credentials, quarantine image, rebuild from trusted commit |
| PII leakage through logs, metrics, traces, or exports | Privacy harm, regulatory exposure | Data minimization; structured log allow-list; redact tokens/passwords/payment data; avoid email/address labels in metric dimensions; retention/access controls; encrypted backups | Automated scans and access audit; restrict access, purge where lawful, rotate exposed secrets, follow incident notification requirements |
| Admin account compromise or insider misuse | Broad customer/catalog/order impact | Admin MFA; least privilege; step-up auth for sensitive actions; no shared accounts; reason/actor audit trail; approval for high-impact refunds/role changes | Alert on unusual admin access and bulk actions; suspend account, preserve audit evidence, review actions and affected users |
| Sensitive browser storage or unsafe redirects | Token theft or phishing after login | No tokens in localStorage; HttpOnly Secure cookies; strict redirect allow-list; CSP and dependency hygiene; session expiry | CSP/auth anomaly monitoring; revoke session, remove redirect/content defect, notify if compromise likely |
| Backups or local dev data exposed | Bulk personal/business data exposure | Encrypt backups; limit access; retention policy; do not copy production data to dev; use synthetic fixtures; verify restore permissions | Audit backup access and data egress; revoke access, rotate credentials, classify exposure and execute incident plan |

## 3. Security controls by layer

### Browser and gateway

- HTTPS only; HSTS after HTTPS deployment is verified.
- Restrictive CORS allow-list; do not combine wildcard origins with credentials.
- Security headers: CSP, HSTS, `X-Content-Type-Options`, frame protection, `Referrer-Policy`, and `Permissions-Policy`.
- Enforce route-specific request size/time limits and tighter auth/payment rate limits.
- Generate or validate a request ID at the edge; do not trust arbitrary client IDs as security identity.
- If cookie authentication is selected, implement CSRF protection for every state-changing route.

### Identity and authorization

- Store only adaptive password hashes; never log credentials or reset tokens.
- Use generic responses for login, registration duplicates, and password reset requests to reduce account enumeration.
- Keep access token lifetime short; rotate and revoke refresh tokens; limit sessions and provide account-wide revocation.
- Validate issuer, audience, signature, expiry, not-before, and permitted algorithms for signed tokens.
- Treat authentication and authorization as distinct checks. Enforce the applicable permission, resource ownership, and lifecycle policy in the service owning the data; a role name or gateway decision alone is insufficient.
- Public registration assigns only `ROLE_USER`. MVP `ROLE_ADMIN` grants/revokes require controlled, audited bootstrap procedures; specialist role records with `is_assignable = FALSE` must be rejected by application code until matching authorization checks and tests are deployed.
- Persist role-assignment changes and their audit records in one transaction. Refund approval must enforce separation of duties in application logic, including rejecting approval by the same human who requested the refund.
- Introduce MFA for administrators before production exposure; establish secure recovery and break-glass procedures.

### Service, data, and messaging

- Use service identity and least privilege for each internal API, database schema, Redis keyspace, and Kafka topic.
- Treat shared Redis as infrastructure, not a trusted shared application datastore: restrict each service to its own key prefix with ACLs, use TLS/private networking, and prohibit generic cross-service key access.
- Encrypt sensitive network links and storage/backups. Keep database/broker/cache endpoints off public networks.
- Use prepared statements, validation at service boundaries, output encoding, and safe serialization defaults.
- Keep payment provider secrets only in a secret manager; verify webhook signatures and idempotency before state changes.
- Store security audit records in a controlled append-only destination with restricted write/read permissions and retention.
- Make events versioned, minimal, integrity-checked, idempotent, and correlated. Use transactional outbox for reliable publication.

### Build, deployment, and operations

- Pin dependencies and base images; run dependency, source, secret, and container scans in CI.
- Require review and protected deployment approvals; minimize CI token permissions; use signed immutable artifacts.
- Run containers as non-root with read-only filesystems where possible and explicit resource limits.
- Separate dev/QA/UAT/prod credentials. Never use local root credentials as an application account in deployed environments.
- Apply migrations through a dedicated job, with a least-privilege DDL account and verified backups.
- Maintain a tested incident response procedure, restore procedure, key rotation procedure, and vulnerability disclosure process.

## 4. Prioritized implementation gates

### Before any internet-facing MVP

- Server-side authorization/ownership tests for every protected endpoint
- Password hashing, lockout/rate limiting, secure session storage, refresh rotation/revocation
- HTTPS, CORS, CSRF strategy, CSP/security headers, request limits, safe errors
- Service-specific database permissions and secret-manager integration
- Payment adapter idempotency and webhook signature verification (even if mock provider is used)
- Logs proven free of passwords, tokens, payment credentials, and unnecessary PII
- Backup/restore and migration failure/recovery rehearsal

### Before live payment enablement

- Provider production credentials in a secret manager, separated by environment
- Verified webhook signing and replay/reordering tests
- Reconciliation for unknown payment outcomes and duplicate callbacks
- Refund authorization, limits, audit trail, and reconciliation
- Security/compliance review for payment data flow; no raw card data through ShopCentral

### Before production scale

- Admin MFA and audited high-impact operations
- Outbox/inbox implementation and Kafka ACL/schema/replay controls
- Load, abuse, failover, backup restore, and disaster-recovery exercises
- Central security monitoring, alert runbooks, incident response exercise
- Independent penetration test and remediation of high/critical findings

## 5. Incident response outline

1. **Detect and classify:** Identify affected accounts, services, data, environments, and time window; preserve relevant audit logs.
2. **Contain:** Revoke sessions/keys, disable compromised identities, isolate workloads, block abusive traffic, or pause checkout/payment transitions as appropriate.
3. **Eradicate:** Patch root cause, rotate secrets, redeploy trusted artifacts, remove malicious content, and validate database/event integrity.
4. **Recover:** Restore from verified backups or replay reconciled events; re-enable traffic gradually with enhanced monitoring.
5. **Notify and learn:** Follow applicable legal/provider notification rules; document timeline and impact; add regression tests, alerts, and controls.

Incident handling should preserve evidence and avoid destructive cleanup until security/legal owners approve it.

## 6. Security verification checklist

- [ ] Anonymous callers cannot read or modify private resources.
- [ ] A customer cannot access another customer's cart, address, profile, or order by changing identifiers.
- [ ] A customer cannot assign roles, status, price, totals, payment status, or inventory through mass assignment.
- [ ] Public registration assigns only `ROLE_USER`; inactive specialist roles cannot be assigned; each role change has an actor/reason audit record.
- [ ] Refund approval rejects same-actor request/approval and enforces the configured limits and approval policy.
- [ ] Login/reset/registration responses do not disclose whether an account exists.
- [ ] CSRF attempts against cookie-authenticated mutations are rejected.
- [ ] Expired, wrong-audience, wrong-issuer, malformed, and revoked credentials are rejected.
- [ ] Refresh-token reuse revokes the session family and creates an alert.
- [ ] Duplicate checkout/payment/refund/webhook operations do not duplicate side effects.
- [ ] Database runtime identities cannot access other schemas or execute DDL.
- [ ] Event consumers handle duplicates, invalid schema, poison messages, and retries safely.
- [ ] Logs/traces/metrics exclude passwords, bearer tokens, payment secrets, and unnecessary PII.
- [ ] Migration failure blocks deployment; recovery does not rely on destructive `clean`.
- [ ] Dependency, secret, container, and source security checks are required CI gates.
