# ShopCentral

ShopCentral is being developed as a single GitHub monorepo with independently deployable Spring services, service-owned MySQL schemas, and a React storefront. The current focus is the backend; frontend and production platform work are intentionally deferred.

## Repository map

- [`backend/database-migration`](backend/database-migration/README.md) — existing Flyway runner and schema migrations.
- [`backend/services/config-service`](backend/services/config-service) — authenticated Config Server with profile-specific service configuration.
- [`backend/services/swagger-service`](backend/services/swagger-service/README.md) — on-demand authenticated Swagger UI for the public APIs.
- [`docs/requirements`](docs/requirements/shopcentral-requirements-refined.md) — current requirements.
- [`docs/architecture`](docs/architecture/SYSTEM-DESIGN.md) — service boundaries, flows, roles, and security.
- [Technology stack gaps and options](docs/architecture/TECH-STACK-GAPS-AND-OPTIONS.md) — current evidence versus future platform capabilities.
- [Security gap assessment](docs/architecture/SECURITY-GAP-ASSESSMENT.md) — prioritized project-specific security verification backlog.
- [Microservices and solution architect roadmap](docs/development/MICROSERVICES-AND-SOLUTION-ARCHITECT-ROADMAP.md) — a staged, hands-on learning plan after ShopCentral.
- [`docs/database`](docs/database/ER-DIAGRAMS.md) — schema diagrams and explanations.
- [`docs/development`](docs/development/REPOSITORY-STRUCTURE-AND-GITHUB.md) — monorepo and GitHub workflow.
- [IntelliJ manual service startup](docs/development/INTELLIJ-MANUAL-SERVICE-STARTUP.md) — import, configure, start, and monitor each backend module individually.
- [Copilot and agent customizations](.github/COPILOT-SETUP.md) — repository instructions, agents, and reusable skills for backend and future React work.
- [`docs/testing`](docs/testing/TESTING-STRATEGY.md) — verification strategy and latest [final test report](docs/testing/FINAL-TEST-REPORT.md).
- [`docs/architecture/FRONTEND-FLOWS-AND-API-GUIDE.md`](docs/architecture/FRONTEND-FLOWS-AND-API-GUIDE.md) — implemented customer/admin journeys and gateway API contracts for frontend planning.

## Backend status

The backend includes the Flyway migration runner, Config Server, on-demand Swagger Service, API Gateway, auth, user, product/inventory, cart, order, and payment services, plus a deterministic local sample-data generator. The automated backend suite currently passes (73 tests, 0 failures). Native-MySQL migrations and representative gateway journeys were verified before Config Server client wiring; the full live journey suite has not yet been rerun with the new remote configuration path. See the [final test report](docs/testing/FINAL-TEST-REPORT.md) for exact evidence and remaining gaps.

Frontend/browser API calls should use `http://localhost:8080`; direct service ports are not Swagger UI entry points. Service-to-service calls remain internal and are not routed through the Gateway.

## Local database

The backend uses the host's native MySQL at `localhost:3306` for local development; Docker is not used for the database. Start the Config Server before Flyway or application services. Profile, secret, and migration setup is documented in [`backend/local/README.md`](backend/local/README.md).

## Local API entry points

| Component | Local URL |
|---|---|
| Config Server (internal bootstrap) | `http://localhost:8888` |
| Swagger Service (on demand) | `http://localhost:8090/swagger-ui/index.html` |
| API Gateway (frontend API base) | `http://localhost:8080` |
| Auth | `http://localhost:8081` |
| User | `http://localhost:8082` |
| Product/inventory | `http://localhost:8083` |
| Cart | `http://localhost:8084` |
| Order | `http://localhost:8085` |
| Payment | `http://localhost:8086` |

Only the on-demand Swagger Service hosts Swagger UI. Its UI is authenticated, is not routed through the Gateway, and stops responding when the service is stopped. API services keep their OpenAPI JSON endpoints private for aggregation; their individual Swagger UIs are disabled.

