# ShopCentral Database ER Diagrams

## Schema ownership and relationship boundary

Each diagram represents a separate service-owned MySQL schema. All solid relationships below are foreign keys inside the same schema. Identifiers referring to another service (such as `user_id` in `orders` or `product_variant_id` in `cart_items`) are logical references only; services must resolve them through APIs/events, not cross-schema SQL or foreign keys.

## 1. `auth_schema` — identity and credentials

```mermaid
erDiagram
    USERS ||--o{ USER_ROLES : assigned
    ROLES ||--o{ USER_ROLES : grants
    ROLES ||--o{ ROLE_PERMISSIONS : contains
    PERMISSIONS ||--o{ ROLE_PERMISSIONS : granted_as
    USERS ||--o{ REFRESH_TOKENS : owns
    REFRESH_TOKENS o|--o| REFRESH_TOKENS : rotates_to
    USERS ||--o{ PASSWORD_RESET_TOKENS : requests
    USERS ||--o{ EMAIL_VERIFICATION_TOKENS : verifies
    ROLES ||--o{ USER_ROLE_AUDIT : recorded_for

    USERS {
        bigint id PK
        varchar email
        varchar email_normalized UK
        varchar password_hash
        varchar account_status
        smallint failed_login_attempts
        datetime locked_until
    }
    ROLES {
        smallint id PK
        varchar role_code UK
        varchar description
        boolean is_assignable
    }
    PERMISSIONS {
        smallint id PK
        varchar permission_code UK
        varchar permission_group
        boolean is_sensitive
    }
    ROLE_PERMISSIONS {
        smallint role_id PK,FK
        smallint permission_id PK,FK
        datetime granted_at
    }
    USER_ROLES {
        bigint user_id PK,FK
        smallint role_id PK,FK
        bigint assigned_by_user_id FK
        datetime assigned_at
        datetime expires_at
    }
    USER_ROLE_AUDIT {
        bigint id PK
        bigint subject_user_id
        bigint actor_user_id
        smallint role_id FK
        varchar event_action
        varchar reason
        datetime occurred_at
    }
    REFRESH_TOKENS {
        bigint id PK
        bigint user_id FK
        binary token_hash UK
        datetime expires_at
        datetime revoked_at
        bigint replaced_by_token_id FK
    }
    PASSWORD_RESET_TOKENS {
        bigint id PK
        bigint user_id FK
        binary token_hash UK
        datetime expires_at
        datetime used_at
    }
    EMAIL_VERIFICATION_TOKENS {
        bigint id PK
        bigint user_id FK
        binary token_hash UK
        datetime expires_at
        datetime verified_at
    }
```

**Explanation:** `users` holds credentials and account state. Roles are assigned through `user_roles`; `role_permissions` maps predefined role records to stable permission codes. V2 seeds `ROLE_USER` and `ROLE_ADMIN` as assignable, while specialist role definitions remain disabled (`is_assignable = FALSE`) until corresponding service checks are implemented. `user_role_audit` records grants, revocations, expiry, and baseline assignments; subject/actor IDs intentionally do not cascade so the audit survives account deletion. Token tables have independent lifecycle/expiry semantics and persist only token hashes. Unique normalized email prevents case-variant duplicate accounts. No default administrator account is created.

## 2. `user_schema` — profiles and addresses

```mermaid
erDiagram
    USER_PROFILES ||--o{ USER_ADDRESSES : has

    USER_PROFILES {
        bigint user_id PK
        varchar first_name
        varchar last_name
        varchar phone_e164
        date date_of_birth
    }
    USER_ADDRESSES {
        bigint id PK
        bigint user_id FK
        varchar address_type
        varchar recipient_name
        varchar address_line_1
        varchar address_line_2
        varchar locality
        varchar administrative_area
        varchar postal_code
        char country_code
        boolean is_default
    }
```

**Explanation:** A profile is a one-to-one extension of the auth account, using the auth account ID as a logical key (no cross-schema FK). Each address stores atomic address fields. A generated nullable key and unique index permit many non-default addresses while ensuring at most one default address per user and address type.

## 3. `product_schema` — catalog, variants, and inventory

```mermaid
erDiagram
    BRANDS o|--o{ PRODUCTS : brands
    CATEGORIES o|--o{ CATEGORIES : parent_of
    PRODUCTS ||--o{ PRODUCT_CATEGORIES : categorized_as
    CATEGORIES ||--o{ PRODUCT_CATEGORIES : includes
    PRODUCTS ||--o{ PRODUCT_TAGS : tagged
    TAGS ||--o{ PRODUCT_TAGS : assigned
    PRODUCTS ||--o{ PRODUCT_OPTIONS : defines
    PRODUCT_OPTIONS ||--o{ PRODUCT_OPTION_VALUES : offers
    PRODUCTS ||--o{ PRODUCT_VARIANTS : sells
    PRODUCT_VARIANTS ||--o{ VARIANT_OPTION_VALUES : has
    PRODUCT_OPTIONS ||--o{ VARIANT_OPTION_VALUES : describes
    PRODUCT_OPTION_VALUES ||--o{ VARIANT_OPTION_VALUES : selected
    PRODUCT_VARIANTS ||--|| INVENTORY : stocked_as
    PRODUCT_VARIANTS ||--o{ INVENTORY_RESERVATIONS : reserved
    PRODUCTS ||--o{ PRODUCT_IMAGES : pictured
    PRODUCT_VARIANTS o|--o{ PRODUCT_IMAGES : variant_image

    BRANDS {
        bigint id PK
        varchar name UK
        varchar slug UK
    }
    CATEGORIES {
        bigint id PK
        bigint parent_id FK
        varchar name
        varchar slug UK
        boolean is_active
    }
    PRODUCTS {
        bigint id PK
        bigint brand_id FK
        varchar name
        varchar slug UK
        text description
        varchar product_status
    }
    PRODUCT_CATEGORIES {
        bigint product_id PK,FK
        bigint category_id PK,FK
        boolean is_primary
    }
    TAGS {
        bigint id PK
        varchar name UK
        varchar slug UK
    }
    PRODUCT_TAGS {
        bigint product_id PK,FK
        bigint tag_id PK,FK
    }
    PRODUCT_OPTIONS {
        bigint id PK
        bigint product_id FK
        varchar option_name
    }
    PRODUCT_OPTION_VALUES {
        bigint id PK
        bigint option_id FK
        varchar option_value
    }
    PRODUCT_VARIANTS {
        bigint id PK
        bigint product_id FK
        varchar sku UK
        bigint unit_price_minor
        char currency_code
    }
    VARIANT_OPTION_VALUES {
        bigint variant_id PK,FK
        bigint option_id PK,FK
        bigint option_value_id FK
    }
    INVENTORY {
        bigint variant_id PK,FK
        int on_hand_quantity
        int reserved_quantity
        int low_stock_threshold
        bigint row_version
    }
    INVENTORY_RESERVATIONS {
        bigint id PK
        bigint variant_id FK
        bigint order_id
        int quantity
        varchar reservation_status
        datetime expires_at
    }
    PRODUCT_IMAGES {
        bigint id PK
        bigint product_id FK
        bigint variant_id FK
        varchar image_url
        smallint display_order
    }
```

**Explanation:** Products, brands, categories, and tags are independent entities. Join tables represent many-to-many classifications. Variant option definitions and values are normalized instead of serialized in a JSON column; composite foreign keys ensure a variant cannot select an option belonging to another product. Each variant has exactly one inventory row. Reservations are separate records so expiry, commit, and release can be tracked without overwriting stock history. `order_id` in reservations is a logical reference to `order_schema`. The product-category foreign key uses `RESTRICT` because MySQL disallows cascading deletes through this generated-key design; a hard-delete workflow must remove category associations explicitly in the same service transaction (soft deactivation is preferred).

## 4. `cart_schema` — persistent cart metadata

```mermaid
erDiagram
    CARTS ||--o{ CART_ITEMS : contains

    CARTS {
        bigint id PK
        bigint user_id UK
        varchar cart_status
        char currency_code
        datetime expires_at
    }
    CART_ITEMS {
        bigint id PK
        bigint cart_id FK
        bigint product_variant_id
        int quantity
        datetime added_at
        datetime updated_at
    }
```

**Explanation:** The user ID is a logical auth-service reference. The `(cart_id, product_variant_id)` unique key prevents duplicate lines for one variant; the variant ID is resolved by the product service. Cart data may be cached in Redis, but this schema provides durable relational metadata and recovery state.

## 5. `order_schema` — order record and historical snapshots

```mermaid
erDiagram
    ORDERS ||--o{ ORDER_ITEMS : contains
    ORDERS ||--o{ ORDER_STATUS_HISTORY : transitions
    ORDERS ||--o{ ORDER_ADDRESSES : snapshots
    ORDERS o|--o{ CHECKOUT_IDEMPOTENCY : deduplicates

    ORDERS {
        bigint id PK
        varchar order_number UK
        bigint user_id
        varchar order_status
        char currency_code
        bigint subtotal_minor
        bigint discount_minor
        bigint tax_minor
        bigint shipping_minor
        bigint total_minor
        datetime placed_at
    }
    ORDER_ADDRESSES {
        bigint order_id PK,FK
        varchar address_type PK
        varchar recipient_name
        varchar address_line_1
        varchar locality
        varchar postal_code
        char country_code
    }
    ORDER_ITEMS {
        bigint id PK
        bigint order_id FK
        bigint product_id
        bigint product_variant_id
        varchar product_name_snapshot
        varchar sku_snapshot
        int quantity
        bigint unit_price_minor
        bigint line_total_minor
    }
    ORDER_STATUS_HISTORY {
        bigint id PK
        bigint order_id FK
        varchar from_status
        varchar to_status
        bigint changed_by_user_id
        datetime changed_at
    }
    CHECKOUT_IDEMPOTENCY {
        bigint id PK
        bigint user_id
        varchar idempotency_key
        binary request_hash
        bigint order_id FK
        datetime expires_at
    }
```

**Explanation:** Order ownership, product, variant, and user IDs are logical cross-service references. Address and item descriptions/prices are immutable snapshots to preserve what the customer purchased even when profile/catalog values later change. Status history records lifecycle transitions. A unique `(user_id, idempotency_key)` scope prevents duplicate checkout work.

## 6. `payment_schema` — provider transactions, refunds, and webhooks

```mermaid
erDiagram
    PAYMENT_TRANSACTIONS ||--o{ REFUNDS : refunded_by

    PAYMENT_TRANSACTIONS {
        bigint id PK
        bigint order_id
        varchar provider_code
        varchar provider_transaction_id
        varchar idempotency_key UK
        bigint amount_minor
        char currency_code
        varchar transaction_status
    }
    REFUNDS {
        bigint id PK
        bigint payment_transaction_id FK
        varchar provider_refund_id
        varchar idempotency_key UK
        bigint amount_minor
        varchar refund_status
        datetime processed_at
    }
    PROVIDER_WEBHOOK_EVENTS {
        bigint id PK
        varchar provider_code
        varchar provider_event_id
        varchar event_type
        varchar processing_status
        datetime received_at
        datetime processed_at
    }
```

**Explanation:** A transaction references an order by logical ID; there is no cross-schema FK. Refunds are separate because one payment can have multiple partial refunds, and each refund has its own idempotency and status. Webhook event IDs are unique per provider to make retries safe. Raw payment credentials and unfiltered provider payloads are intentionally not stored.

## Normalization and indexing principles

- Lookup entities use primary keys and stable unique business keys; repeating or multi-valued attributes are represented by child or association tables.
- Many-to-many relationships use junction tables with composite primary keys.
- Operational state (inventory, reservations, order status transitions, payment/refund attempts) is separated from descriptive entities.
- Order snapshots are intentional historical facts. They preserve purchase-time values and are not used as mutable copies of catalog/profile records.
- Foreign-key columns are indexed by their constraints or explicit secondary indexes. Composite indexes follow common query prefixes such as `(user_id, placed_at)` and `(status, expires_at)`.
- Unique indexes enforce email, SKU, slug, order number, webhook event, and idempotency uniqueness.
- Check constraints reject invalid states, amounts, quantities, and status values. Service code must additionally enforce legal state transitions and aggregate invariants.
- No migration seeds users, passwords, products, or transactions. Only stable role lookup rows are inserted.
