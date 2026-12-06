# ShopCentral Monorepo Structure and GitHub Workflow

## 1. Recommendation

Use **one GitHub repository (a monorepo)** for the ShopCentral product. Keep independently deployable services in distinct folders, but version their source, database migrations, frontend, infrastructure, tests, and documentation together.

This makes one reviewed commit able to update an API contract, its producer/consumer, migration, and deployment configuration consistently. A monorepo does **not** make the services a runtime monolith: each service still builds and deploys independently.

Do not create a nested Git repository or Git submodule for each service. Avoid checking in generated build output, credentials, database data, or backup copies.

## 2. Recommended target layout

```text
shopcentral-system/
├── README.md
├── CONTRIBUTING.md
├── LICENSE
├── .gitignore
├── .editorconfig
├── .gitattributes
├── .github/
│   ├── CODEOWNERS
│   ├── pull_request_template.md
│   └── workflows/
│       ├── backend-ci.yml
│       ├── frontend-ci.yml
│       ├── migration-validation.yml
│       └── security-scans.yml
├── docs/
│   ├── requirements/
│   │   └── shopcentral-requirements-refined.md
│   ├── architecture/
│   │   ├── SYSTEM-DESIGN.md
│   │   ├── USER-ADMIN-FLOWS.md
│   │   └── SECURITY-THREAT-MODEL.md
│   ├── database/
│   │   ├── ER-DIAGRAMS.md
│   │   └── MIGRATIONS.md
│   └── development/
│       └── prompts.md
├── frontend/
│   └── storefront/
│       ├── package.json
│       ├── package-lock.json
│       ├── vite.config.ts
│       └── src/
├── backend/
│   ├── pom.xml                     # Maven aggregator and shared dependency management
│   ├── services/
│   │   ├── api-gateway/
│   │   ├── discovery-service/
│   │   ├── config-service/
│   │   ├── swagger-service/       # on-demand aggregated API documentation
│   │   ├── auth-service/
│   │   ├── user-service/
│   │   ├── product-service/
│   │   ├── cart-service/
│   │   ├── order-service/
│   │   ├── payment-service/
│   │   └── notification-service/
│   └── database-migration/
│       ├── pom.xml
│       └── src/
│           ├── main/java/
│           ├── main/resources/
│           │   ├── application.properties
│           │   ├── application-dev.properties
│           │   ├── application-qa.properties
│           │   ├── application-uat.properties
│           │   ├── application-prod.properties
│           │   └── db/migration/
│           │       ├── auth/
│           │       ├── user/
│           │       ├── product/
│           │       ├── cart/
│           │       ├── order/
│           │       └── payment/
│           └── test/
├── platform/
│   ├── compose/
│   │   ├── compose.yaml
│   │   └── .env.example
│   ├── kubernetes/
│   │   ├── base/
│   │   └── overlays/
│   │       ├── qa/
│   │       ├── uat/
│   │       └── prod/
│   └── scripts/
│       ├── local/
│       └── ci/
└── test/
    ├── contract/
    ├── integration/
    └── e2e/
```

### Directory ownership

- **`frontend/storefront`**: React/TypeScript application only. Keep its npm lockfile beside `package.json`.
- **`backend/services/<service>`**: one independently deployable Spring service per folder. Each owns its API, application logic, tests, Dockerfile, and runtime configuration.
- **`backend/database-migration`**: one operator/CI-invoked Flyway runner with migrations for all service-owned schemas. It is not a request-serving production microservice.
- **`backend/pom.xml`**: Maven reactor for Java builds and common dependency/plugin management. Use a Spring Boot/Spring Cloud BOM compatible with the selected versions. Keep service dependencies explicit; do not make all services depend on a broad shared module.
- **`platform/compose`**: local-only infrastructure composition (MySQL, Redis, Kafka, and selected services). Use a non-secret `.env.example`; ignore the real `.env`.
- **`platform/kubernetes`**: environment overlays and manifests/Helm deployment assets. Do not put secret values in checked-in manifests.
- **`docs`**: reviewed product requirements, design, database, security, and onboarding documentation. Keep one canonical copy of each document.
- **`test`**: cross-service tests that do not naturally belong to one service. Unit tests remain next to the code they test.

Do not create a generic `common` library merely to share a few DTOs. Shared libraries create release coupling; prefer versioned API/event contracts and small focused modules only when multiple services genuinely share stable code.

## 3. Consolidating the current workspace

The source workspace contained root-level legacy design files, an older `flyway-migration-service`, a newer migration project and its docs, and a backup directory. The newer runner and canonical documents have now been relocated into `github-repo`; the older project and backup remain outside this repository pending review.

1. Build and validate `backend/database-migration`, then verify its migrations against disposable MySQL before retiring the older project.
2. Keep one canonical Flyway project and one migration history per schema; do not retain two independently editable projects with overlapping schemas/migrations.
3. The refined requirements and current architecture/database/development documents are under `docs/`; update relative links when adding or moving documents.
4. Review the older `flyway-migration-service` and backup contents before excluding or archiving them. Do not blindly copy backups or delete files.
5. Add application-service folders only with buildable source, tests, and API documentation. Frontend and production-platform work follows backend verification.
6. Add and verify local test infrastructure and deterministic seed data without placing generated build output or environment secrets in the repository.

Keep the current nested `copilot` working area out of the final repository layout; flatten the selected deliverables into the target directories above. Do not commit generated `target/` directories from Maven builds.

## 4. Root files to add before the first push

### `.gitignore`

At minimum, exclude:

```gitignore
# Secrets and local overrides
.env
.env.*
!.env.example
**/application-local.properties
**/application-local.yml
*.pem
*.key

# Java / Maven
**/target/
*.class
*.log

# Node / frontend
**/node_modules/
**/dist/
**/.vite/
npm-debug.log*

# IDE and OS
.idea/
.vscode/
*.iml
.DS_Store
Thumbs.db

# Local database / backup artifacts
*.sql.gz
*.bak
**/mysql-data/
**/redis-data/
```

Adapt ignore patterns to the project. Do not ignore source migrations such as `V1__*.sql`. Do not add a blanket `*.sql` ignore.

### Configuration and secrets

- Commit profile templates and `.env.example` with variable names and safe placeholders only.
- Do not commit the requested local `root/password` credential. Keep local credentials in an ignored file or environment variables and have checked-in configuration read from environment variables.
- Use separate database users per service and a dedicated migration identity outside local development.
- Configure GitHub Actions secrets/environments for deployment credentials. Never write secrets to workflow logs.
- Before pushing, run a secret scanner and inspect the staged diff, not just the working tree.

## 5. GitHub workflow

### First repository creation

1. Create an **empty** GitHub repository named `shopcentral-system`. Do not initialize it with another README/license if those files already exist locally.
2. From the repository root, confirm the intended root is the directory containing the final `README.md`, `backend`, `frontend`, `platform`, and `docs`.
3. Add `.gitignore` and remove secrets/build output from the working tree before staging.
4. Initialize and inspect the first commit:

```powershell
git init -b main
git add .
git status --short
git diff --cached --check
```

Review the staged paths and file content. Confirm that no `.env`, passwords, keys, database dumps, `target`, `node_modules`, or backup directory is staged. Then:

```powershell
git commit -m "Initial ShopCentral monorepo"
git remote add origin https://github.com/<organization-or-user>/shopcentral-system.git
git push -u origin main
```

Use GitHub CLI or SSH instead of HTTPS if preferred. Do not put a personal access token in the remote URL.

### Normal changes

- Work in a short-lived branch: `feature/<issue>-<short-name>` or `fix/<issue>-<short-name>`.
- Make a focused change and include its tests, migration, and documentation together when they are part of the same feature.
- Open a pull request; require CI, review, migration validation, and security checks before merge.
- Protect `main`; prohibit force pushes and direct unreviewed deployment changes.
- Tag releases and deploy only immutable commit/image versions.
- Use CODEOWNERS for security, database migrations, and deployment files.

## 6. CI checks for a monorepo

Run checks only for affected components where practical, plus contract/security checks that cover cross-service boundaries:

| Area | Pull request checks |
|---|---|
| Backend | Maven compile, unit/integration tests, formatting/static analysis, dependency scan |
| Frontend | Locked install (`npm ci`), lint, type-check, tests, production build |
| Migrations | Naming/SQL checks, Flyway validation, clean MySQL integration test, compatibility review |
| Contracts | REST/event schema compatibility and consumer contract checks |
| Containers | Build and scan affected images; verify non-root user and health checks |
| Security | Secret scan, dependency/SCA scan, source analysis, container scan; fail on policy-defined critical/high findings |
| Docs | Link/file checks for changed documentation |

Database migrations should be validated against a disposable MySQL instance in CI. Production migrations run as a separate gated job before application rollout; the application services must not run with DDL permissions.

## 7. Repository onboarding checklist

- [ ] One Git repository at the workspace root; no nested `.git` directories or submodules.
- [ ] One canonical copy of each requirements/design/schema document.
- [ ] One canonical Flyway project and one migration history per schema.
- [ ] Every application service can build and run independently.
- [ ] Root README explains prerequisites, local startup, tests, profiles, and service links.
- [ ] `.gitignore`, `.editorconfig`, and `.env.example` are present.
- [ ] No credential or private key is in the index or commit history.
- [ ] Maven/npm lock and wrapper files are committed where applicable.
- [ ] CI validates affected modules and the migration path.
- [ ] Main branch protections and required reviewers are enabled.

## 8. Suggested first commit boundary

The first push can contain the monorepo skeleton, approved documentation, the canonical Flyway migration runner, database migrations, local compose infrastructure, and CI scaffolding. Add backend/frontend service scaffolds in subsequent focused commits if they are not yet buildable. A single repository push does not require every planned service to be implemented; avoid checking in empty or misleading placeholder services.
