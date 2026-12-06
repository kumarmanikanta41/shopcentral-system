# Microservices and Solution Architect Roadmap

**Audience:** Java engineer with 15+ years of experience  
**Starting point:** Complete a deliberate hands-on pass through ShopCentral before beginning these extensions.

## Career direction

Your Java experience is a strong base. To become an end-to-end microservice developer and solution architect, build evidence beyond framework fluency: distributed data and failure semantics, application and platform security, delivery automation, production operations, architecture trade-offs, and clear technical communication.

Use ShopCentral as the learning laboratory. Do not try to implement every technology at once. Each stage should leave behind a working increment, automated evidence, and an architecture decision that explains why the chosen approach fits.

## Entry gate: finish ShopCentral first

Before adding the roadmap technologies, be able to:

- Start the documented local stack from a clean checkout and explain its startup/configuration sequence.
- Trace registration, login, catalog, cart, checkout, payment outcome, and order history through Gateway, services, database transactions, and events where implemented.
- Run migrations against an empty disposable MySQL database and verify the resulting schemas, indexes, constraints, and seed counts.
- Explain the owner of every table, API, event, and authorization decision.
- Re-run the tests and identify exactly which tests are unit, service integration, contract, and end-to-end.
- Close the Config Server startup and live-flow gaps recorded in the [Final Test Report](../testing/FINAL-TEST-REPORT.md).

Do not treat the current passing unit-oriented Maven suite as proof of production readiness.

## Learning roadmap

The durations below are suggested ranges, not deadlines. Adjust them to your available study time. The exit evidence matters more than the calendar.

### Stage 1 - Distributed systems and service correctness

**Focus:** deadlines, retries, idempotency, consistency, ownership, and partial failure.

- Draw sequence diagrams for checkout and payment, including timeout, duplicate request, and service outage paths.
- Implement bounded timeouts and safe retry policies for internal HTTP calls.
- Test duplicate checkout/payment requests and concurrent inventory reservations against a real disposable MySQL instance.
- Use an outbox/inbox pattern for one event-driven flow; prove that a crash between DB commit and event publication does not lose or duplicate business effects.
- Explain why the order workflow is a Saga and document compensation and reconciliation behavior.

**Exit evidence:** repeatable integration tests for duplicate, concurrent, and partial-failure scenarios; one ADR describing consistency trade-offs.

### Stage 2 - API and event contract governance

**Focus:** versioning and independently deployable producers/consumers.

- Establish compatibility rules for REST/OpenAPI and event schemas.
- Add contract tests between Gateway/services and between Kafka producers/consumers.
- Add schema validation, event versioning, unknown-version handling, bounded retries, and DLQ replay rules.
- Define error, pagination, correlation, and idempotency conventions consistently.

**Exit evidence:** CI rejects a breaking contract change without an explicit version/migration plan.

### Stage 3 - Identity, authorization, and application security

**Focus:** threat-informed implementation, not just token issuance.

- Complete authorization tests for every resource boundary, including cross-user access and privileged actions.
- Exercise refresh-token rotation/reuse, password reset, account disablement, signing-key rotation, and admin MFA.
- Implement OIDC Authorization Code + PKCE with an IdP such as Keycloak as a learning integration; retain fine-grained authorization in the owning services.
- Close the high-priority items in [Security Gap Assessment](../architecture/SECURITY-GAP-ASSESSMENT.md).
- Add automated dependency/source/secret checks and a scoped DAST process.

**Exit evidence:** reviewed threat model, security regression suite, and documented identity/session flow with failure cases.

### Stage 4 - CI/CD and supply-chain security

**Focus:** reliable delivery from commit to deployable artifact.

- Build Maven services independently and as a reactor; add frontend checks when the UI is introduced.
- Create protected CI workflows with least-privilege tokens and reproducible build inputs.
- Build minimal non-root container images; scan dependencies and images; generate an SBOM; sign or otherwise attest published artifacts.
- Automate disposable-MySQL migration checks and prevent unsafe migrations from deploying.
- Add environment approvals and a deployment rollback/forward-fix policy.

**Exit evidence:** a commit produces tested, scanned, immutable artifacts and a traceable deployment to a non-production environment.

### Stage 5 - Observability and operations

**Focus:** detect and diagnose a failed user journey quickly.

- Instrument traces across Gateway, synchronous calls, and asynchronous message context with OpenTelemetry.
- Export service and JVM metrics; build dashboards for latency, error rates, saturation, queue lag, and database pools.
- Centralize structured logs with correlation IDs and sensitive-field redaction.
- Define service-level indicators/objectives and actionable alerts; avoid alerts on every transient exception.
- Run an incident exercise: failed checkout dependency, leaked test credential, or poison event.

**Exit evidence:** one dashboard and trace can explain a failed checkout without searching each service manually; an incident runbook is exercised.

### Stage 6 - Cloud-native deployment and infrastructure as code

**Focus:** repeatable environments, least privilege, and safe releases.

- Select one learning platform first: a local Kubernetes distribution or one cloud-managed Kubernetes service.
- Package services with Helm or Kustomize; use Terraform/OpenTofu for provisioned resources where appropriate.
- Add readiness/liveness probes, resource requests/limits, network policies, Pod Security controls, workload identity, and private service/database access.
- Use a managed secrets mechanism; keep secret values out of Git, image layers, and deployment logs.
- Deploy the migration runner as a separate controlled job and demonstrate rolling compatibility.

**Exit evidence:** an environment can be provisioned from code, deployed, observed, and safely rolled back without manual secret copying.

### Stage 7 - Performance, reliability, and data evolution

**Focus:** evidence-driven scaling and operational cost.

- Establish load profiles for catalog, login, and checkout; measure p95/p99 latency, saturation, and database query plans.
- Add caching only for measured bottlenecks; test invalidation, stale reads, cache outage, and recovery.
- Test Kafka backpressure, consumer restart, duplicate delivery, and replay limits.
- Practice schema evolution with expand/contract migrations and a restore from encrypted backup.
- Document RTO/RPO, capacity assumptions, and cost drivers.

**Exit evidence:** performance results and a tested recovery exercise, with decisions based on measurements rather than assumptions.

### Stage 8 - End-to-end product and architecture portfolio

**Focus:** a complete product story and decision quality.

- Build the storefront/admin experience against Gateway contracts and test it in a real browser.
- Integrate payment and notification sandbox providers without introducing real payment data into ShopCentral.
- Prepare C4 context/container/component diagrams, sequence diagrams, ADRs, threat model, deployment view, and SLOs.
- Write a concise architecture case study: requirements, alternatives, trade-offs, failure modes, cost, migration path, and what you would change at larger scale.
- Practice explaining when *not* to use microservices and how you would split/merge boundaries based on domain and team structure.

**Exit evidence:** a reviewer can run the system, inspect the evidence, and understand the major decisions without relying on a verbal walkthrough.

## Suggested portfolio milestones

1. **Verified ShopCentral baseline:** clean local setup, end-to-end test report, schema ownership map, and known-gap register.
2. **Reliable checkout:** outbox/inbox, idempotency, concurrency protection, reconciliation, and failure injection tests.
3. **Secure deployable backend:** OIDC/MFA decision, CI gates, secret manager, hardened images, and non-production deployment.
4. **Observable system:** distributed traces, SLO dashboards, alerting, and an incident exercise.
5. **Architecture case study:** clear diagrams and ADRs with alternatives, limitations, and costs.

## Personal study rhythm

- Spend most time building and validating a working slice; use focused reading to resolve an immediate design question.
- For each new component, write a one-page ADR: problem, options, chosen option, consequences, operational cost, and revisit trigger.
- Keep a "production evidence" checklist separate from feature completion.
- Ask for design review on one concrete artifact at a time: an ADR, threat model, sequence, migration, or failure test.
- Avoid collecting certifications before you have hands-on evidence. A cloud or Kubernetes certification can help after you have deployed and operated the corresponding system.

## Further reading inside this project

- [Technology Stack Gaps and Options](../architecture/TECH-STACK-GAPS-AND-OPTIONS.md)
- [System Design](../architecture/SYSTEM-DESIGN.md)
- [Security Threat Model](../architecture/SECURITY-THREAT-MODEL.md)
- [Security Gap Assessment](../architecture/SECURITY-GAP-ASSESSMENT.md)
- [Testing Strategy](../testing/TESTING-STRATEGY.md)
