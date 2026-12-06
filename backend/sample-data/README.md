# ShopCentral local sample data

This standalone Java/JDBC utility populates the six already-migrated ShopCentral schemas with deterministic local fixtures. It is separate from Flyway; it does not add or modify migration files. It never creates or drops a schema, and it only opens connections to these exact databases:

- `shopcentral_auth_schema`
- `shopcentral_user_schema`
- `shopcentral_product_schema`
- `shopcentral_cart_schema`
- `shopcentral_order_schema`
- `shopcentral_payment_schema`

The JDBC endpoint must be loopback (`localhost`, `127.0.0.1`, or `[::1]`). A database path in the supplied URL is rejected; the loader selects the six allow-listed database names itself and verifies `SELECT DATABASE()` before use. No SQL is issued against any other database/schema. The default non-secret connection settings are `jdbc:mysql://localhost:3306/` and user `root`. The password is required through `SAMPLE_DATA_DB_PASSWORD`; passwords are not accepted as command-line options.

## Run

Prerequisites: Java 25, Maven 3.9+, MySQL 8+, and the six schemas already migrated by `backend\database-migration`. The account must have insert/read access to the fixture tables. This utility does not start MySQL, use Docker, or run Flyway.

From `backend\sample-data`, the exact default PowerShell commands are:

```powershell
mvn clean package
java -jar target\shopcentral-sample-data-1.0.0-SNAPSHOT.jar
```

Set the connection values in the current process environment, sourcing the password from your local secret manager or existing environment:

```powershell
$env:SAMPLE_DATA_JDBC_URL = "jdbc:mysql://localhost:3306/"
$env:SAMPLE_DATA_DB_USERNAME = "root"
$env:SAMPLE_DATA_DB_PASSWORD = $MySqlPassword
java -jar target\shopcentral-sample-data-1.0.0-SNAPSHOT.jar
```

Only the non-secret URL and username may be supplied as command-line options. The password cannot be passed as a process argument. The loader rejects remote hosts and database paths.

The documented test-only password for all 30 fixture accounts is **`ShopCentral-Sample-Only-2026!`**. Passwords are stored as BCrypt hashes. Never use this password or these accounts outside a local development/test environment.

## Fixtures and expected row counts

Each count below is the number of rows inserted by this fixture set, not a count of the whole database. Totals include no Flyway history rows.

| Schema | Table row counts | Schema total |
|---|---|---:|
| `shopcentral_auth_schema` | `users` 30, `user_roles` 30, `user_role_audit` 30 | **90** |
| `shopcentral_user_schema` | `user_profiles` 30, `user_addresses` 60 (shipping + billing per account) | **90** |
| `shopcentral_product_schema` | `brands` 20, `categories` 20, `products` 10,000, `product_categories` 10,000, `tags` 10, `product_tags` 20,000, `product_options` 10,000, `product_option_values` 30,000, `product_variants` 30,000, `variant_option_values` 30,000, `inventory` 30,000, `product_images` 10,000 | **180,050** |
| `shopcentral_cart_schema` | `carts` 30, `cart_items` 60 | **90** |
| `shopcentral_order_schema` | `orders` 20, `order_addresses` 40, `order_items` 20, `order_status_history` 54, `checkout_idempotency` 20 | **154** |
| `shopcentral_payment_schema` | `payment_transactions` 20, `refunds` 4, `provider_webhook_events` 20 | **44** |
| **All six schemas** | **180,518 fixture rows** | **180,518** |

There are three accounts for each catalog role: `ROLE_USER`, `ROLE_ADMIN`, `ROLE_CATALOG_MANAGER`, `ROLE_INVENTORY_MANAGER`, `ROLE_ORDER_MANAGER`, `ROLE_CUSTOMER_SUPPORT`, `ROLE_FINANCE`, `ROLE_ANALYST_READ_ONLY`, `ROLE_ACCESS_ADMIN`, and `ROLE_STORE_OWNER`. Every product has one brand, one primary category, two tags, a `Size` option with `S`/`M`/`L` values, three variants with valid option-value relations, inventory rows, and an image. Order fixtures cover all supported order states, status transitions, checkout/payment idempotency, and representative refund/webhook outcomes.

## Safety and idempotency

- The loader only inserts; it contains no `UPDATE`, `DELETE`, `DROP`, `CREATE`, `REPLACE`, or upsert statements. User data is never overwritten or removed.
- It verifies all required tables and the exact expected ten V1/V2 roles before writing. It does not change role definitions, permissions, or `is_assignable`.
- Before the first insert, it checks fixture-specific ID ranges and reserved email/slug/SKU/order/idempotency prefixes across all six schemas. If every fixture row already exists, it validates sample account identities/role assignments, reports a no-op, and changes nothing. If it finds a partial or conflicting fixture set, it fails before writes and lists mismatching fixture scopes; it will not try to repair or delete anything.
- Writes use prepared statements and explicit deterministic IDs. All six schema connections are held in transactions while inserting, with rollback on failure. Since MySQL commits are per connection, a process failure during the final multi-schema commit can leave a partial set; the next run will detect and refuse it for manual local recovery.
- The data model intentionally keeps cross-service identifiers logical (no cross-schema foreign keys); each service schema is written only through its own selected connection.

### Staff role bootstrap note

The fixture intentionally inserts sample `user_roles` and matching `user_role_audit` grant records for all catalog roles as an explicitly controlled **local bootstrap**. This includes seeded records whose role catalog entries are `is_assignable = FALSE` (specialist roles and `ROLE_STORE_OWNER`). The loader does not make those roles assignable or define a production assignment path. This exception is strictly for local test identities, is not permission for public registration or production role provisioning, and must remain gated by application-side authorization policy.

## Tests

Run `mvn test` from this directory. The focused tests cover loopback/schema allow-listing, role/catalog and expected row totals, BCrypt fixture-password verification, and argument parsing. They do not connect to MySQL.
