# ShopCentral Database Migration Service

Standalone Spring Boot + Flyway runner for creating and migrating the six ShopCentral schemas. Run it from this directory; it creates each schema if absent, then applies that schema's versioned migrations. It does not expose a network API and never runs `flyway clean`.

## Requirements

- Java 25
- Maven 3.9+
- MySQL 8.0+ reachable from the host
- A running Config Server and a MySQL account with permission to create the six databases and tables.

The native local MySQL server must already be running on `localhost:3306`. The `dev` profile obtains its JDBC host, username, and password from Config Server; the local config uses `root` for the database username and reads the password from the Config Server's environment-provided secret. Schema initialization requires `CREATE DATABASE`; the migration user also needs `CREATE`, `ALTER`, `INDEX`, `REFERENCES`, `INSERT`, `UPDATE`, and `DELETE` privileges in the target schemas. For production, provision schemas and a least-privilege migration account through the platform's database provisioning process instead of running this service as root.

## Run locally

Start `config-service` first with the required Config Server credentials and database secret environment variables described in [the local backend setup](../local/README.md). Then, from `backend\database-migration`:

```powershell
mvn spring-boot:run "-Dspring-boot.run.profiles=dev"
```

Or build and run the executable jar:

```powershell
mvn clean package
java -jar target\shopcentral-db-migration-1.0.0-SNAPSHOT.jar --spring.profiles.active=dev
```

The process exits after Flyway completes or returns a non-zero error if connection, validation, or migration fails. Re-running is safe: Flyway tracks each schema independently in that schema's `flyway_schema_history` table.

## Profiles

| Profile | Configuration source |
|---|---|
| `dev` | Config Server `shopcentral-db-migration` configuration; native MySQL at `localhost:3306`, local-only |
| `qa` | Config Server QA profile; environment-specific host and migration account |
| `uat` | Config Server UAT profile; environment-specific host and migration account |
| `prod` | Config Server production profile; environment-specific host and migration account |

Set `SPRING_PROFILES_ACTIVE` or pass `--spring.profiles.active=<profile>` when running the executable jar. Config Server client credentials use `CONFIG_SERVER_USERNAME`, `CONFIG_SERVER_PASSWORD`, and optionally `CONFIG_SERVER_URI`. Do not use the development profile or shared root credentials in QA, UAT, or production; provide profile credentials through the secret manager.

## Schemas and tables

| Schema | Tables |
|---|---|
| `shopcentral_auth_schema` | `users`, `roles`, `permissions`, `user_roles`, `role_permissions`, `user_role_audit`, `refresh_tokens`, `password_reset_tokens`, `email_verification_tokens` |
| `shopcentral_user_schema` | `user_profiles`, `user_addresses` |
| `shopcentral_product_schema` | `brands`, `categories`, `products`, `product_categories`, `tags`, `product_tags`, `product_options`, `product_option_values`, `product_variants`, `variant_option_values`, `inventory`, `inventory_reservations`, `product_images` |
| `shopcentral_cart_schema` | `carts`, `cart_items` |
| `shopcentral_order_schema` | `orders`, `order_addresses`, `order_items`, `order_status_history`, `checkout_idempotency` |
| `shopcentral_payment_schema` | `payment_transactions`, `refunds`, `provider_webhook_events` |

All schema names use the `shopcentral_` prefix. Existing unprefixed schemas are not renamed or copied by this runner; plan and validate an explicit data migration before switching a database that contains existing data.

The Mermaid ER diagrams and schema explanations are in [ER-DIAGRAMS.md](../../docs/database/ER-DIAGRAMS.md).

## System design

- [SYSTEM-DESIGN.md](../../docs/architecture/SYSTEM-DESIGN.md) — architecture, service responsibilities/technology, data ownership, checkout Saga, deployment, and operations.
- [USER-ADMIN-FLOWS.md](../../docs/architecture/USER-ADMIN-FLOWS.md) — registration, profile changes, customer/admin permissions, login, checkout, and inter-service communication.
- [ROLE-AND-PERMISSION-MODEL.md](../../docs/architecture/ROLE-AND-PERMISSION-MODEL.md) — researched commerce role patterns, system actors, requirements traceability, ShopCentral role catalogue, permission mapping, assignment lifecycle, and security tests.
- [SECURITY-THREAT-MODEL.md](../../docs/architecture/SECURITY-THREAT-MODEL.md) — defensive threat register, preventive/detective controls, release gates, and incident response.
- Redis is shared infrastructure, not a standalone cache microservice. Cache ownership, key patterns, TTLs, invalidation, and failure behavior are documented in [SYSTEM-DESIGN.md](../../docs/architecture/SYSTEM-DESIGN.md#5-cache-design-and-ownership) and [USER-ADMIN-FLOWS.md](../../docs/architecture/USER-ADMIN-FLOWS.md#cache-behavior).
- [REPOSITORY-STRUCTURE-AND-GITHUB.md](../../docs/development/REPOSITORY-STRUCTURE-AND-GITHUB.md) — monorepo layout, GitHub setup, and CI workflow.
- [TESTING-STRATEGY.md](../../docs/testing/TESTING-STRATEGY.md) — backend test levels, planned Swagger URLs, sample data, and completion gates.

## Data design notes

- Schemas are service-owned. References to another service's identifiers (for example `user_id`, `product_variant_id`, or `order_id`) are logical references; there are intentionally no cross-schema foreign keys.
- Product option values are normalized into option, value, and variant mapping tables. Categories, tags, and products use explicit many-to-many join tables.
- A unique generated-key index allows at most one primary category per product. Because MySQL disallows cascading deletes through this generated-key design, a hard-delete flow must explicitly remove category associations in the catalog-service transaction; soft deactivation is preferred. The catalog service must also ensure every active product is assigned to at least one category.
- Authentication roles and permissions are normalized through `roles`, `permissions`, and `role_permissions`. Assignment changes are audited; role activation and test-account assignment must be gated on the matching application authorization checks. Refresh/reset/verification tokens are represented by SHA-256 hashes, never raw bearer tokens.
- Product inventory is separate from product descriptions and variant pricing. Reservations are owned by the product/inventory schema and can expire or be committed/released.
- Order address, product name, SKU, unit price, tax, and discount values are immutable purchase-time snapshots. These are intentional historical snapshots, not duplicated live catalog state.
- All monetary values use integer minor units with an ISO 4217 currency code. Applications must use checked arithmetic and calculate order totals consistently.
- Foreign keys, unique constraints, check constraints, and query-oriented composite indexes enforce integrity and support common lookups.
- Production migrations do not create sample accounts, products, or payment data. Local test data belongs in an explicit development-only fixture after service flows are available.

## Migration lifecycle

Each schema has a separate Flyway version sequence and a separate `flyway_schema_history` table. The auth schema uses `V1` for identity/roles and `V2` for permissions and assignment auditing. Once applied to a shared database, do not edit or renumber an applied migration; add a new versioned migration instead. Take backups and test migrations before applying to UAT or production.
