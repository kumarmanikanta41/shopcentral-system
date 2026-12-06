# ShopCentral Cart Service

Spring Boot 4.2 / Java 25 service on port `8084`. It stores one owner-scoped cart in `shopcentral_cart_schema`, using the existing `carts` and `cart_items` tables. This module does not add or alter migrations and does not connect to a database as part of its tests.

## Run locally

Install/use MySQL with the existing cart schema migration applied, then start with the local profile:

```powershell
$env:SPRING_PROFILES_ACTIVE = "dev"
$env:DB_URL = "jdbc:mysql://127.0.0.1:3306/shopcentral_cart_schema?useSSL=false&allowPublicKeyRetrieval=true&connectionTimeZone=UTC"
$env:DB_USERNAME = "root"
$env:DB_PASSWORD = "<your-local-mysql-password>"
$env:JWT_SECRET = "<same-32-byte-or-longer-secret-used-by-auth-service>"
mvn spring-boot:run
```

The `dev` profile defaults only the local MySQL URL and username. Set `DB_PASSWORD` and `JWT_SECRET` in the process environment; credentials and signing secrets are not stored in the repository. Other profiles must supply `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, and `JWT_SECRET` through environment/secret management. Use the same `JWT_SECRET` as auth-service; tokens must use HS256 and `iss=shopcentral-auth`. Secrets must be at least 32 bytes. The cart endpoints require a `ROLE_USER` in the JWT `roles` claim; the `permissions` claim is also mapped to authorities. The owner is always the numeric JWT `sub`.

## Cart API

All cart endpoints require a bearer access token.

| Method | Path | Behavior |
|---|---|---|
| `GET` | `/api/v1/cart` | Return or initialize the authenticated owner's cart |
| `POST` | `/api/v1/cart/items` | Upsert a variant and desired quantity |
| `PUT` | `/api/v1/cart/items/{variantId}` | Set a variant's desired quantity |
| `DELETE` | `/api/v1/cart/items/{variantId}` | Remove the variant, idempotently |

`POST` body: `{"variantId": 123, "quantity": 2}`. It sets the desired line quantity (rather than incrementing it), so repeating the request is safe alongside the database uniqueness constraint on `(cart_id, product_variant_id)`. Quantities are limited to `1..99`.

The success envelope follows the repository contract: `success`, `data`, `timestamp`, and `requestId`. Cart data is `{ "cartId", "currencyCode", "items": [{ "itemId", "variantId", "quantity" }] }`. `itemId` is the cart row ID. There are deliberately no owner IDs, prices, subtotals, taxes, or totals in the API. Extra client fields such as `ownerId` or price fields are ignored and never persisted. Errors use the matching `success:false`, `error:{code,message,fieldErrors}`, `timestamp`, and `requestId` envelope. Health probes are at `/actuator/health/liveness` and `/actuator/health/readiness`. Swagger UI is available only through the authenticated Swagger Service; keep this service's OpenAPI JSON private.

Every read/mutation is transactionally scoped to the JWT subject. `carts.uq_carts_user` creates one cart per owner; `cart_items.uq_cart_items_cart_variant` makes line creation conflict-safe. Mutations use absolute quantity upserts, and delete is safe to retry. This service stores opaque variant IDs and does not currently call product-service to resolve variants. The cart does not price, total, or reserve inventory: checkout must obtain current price/currency from product/order services and validate/reserve stock at checkout.

## Checkout-facing product/inventory contract

The product service remains authoritative for current catalog and inventory state. The order service consumes these contracts during checkout; the cart service itself does not reserve stock:

- `GET /api/v1/products/variants/{variantId}` returns current `productId`, `variantId`, `productName`, `sku`, `unitPriceMinor`, `currencyCode`, and `active`/`available` state.
- The order service uses product-service internal inventory reservation, commit, and release endpoints to hold stock during checkout, commit it after capture, and compensate failed/cancelled flows.

Cart item rows contain only opaque variant IDs and quantities; they are not price snapshots. Reservation creation/release belongs to checkout/order orchestration and product inventory ownership, so this cart service does not expose a competing reservation API or claim a stock hold when editing a cart.

## Verification

```powershell
mvn test
mvn package
```
