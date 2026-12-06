# ShopCentral Frontend Flows and API Guide

This guide describes the currently implemented backend contracts for frontend planning. It is an implementation guide, not a promise that every target capability in [SYSTEM-DESIGN.md](SYSTEM-DESIGN.md) is already live. See the [final test report](../testing/FINAL-TEST-REPORT.md) for the routes exercised and known gaps.

## API base and conventions

- Browser API base URL: `http://localhost:8080` locally; use the deployed Gateway URL in other environments.
- Send all customer/admin API requests to the Gateway. Do not call ports 8081–8086 from a deployed browser.
- For authorized testing, start the on-demand Swagger Service at `http://localhost:8090/swagger-ui/index.html` and authenticate. It aggregates the public API specs and rewrites “Try it out” to the Gateway. Individual API service UIs are disabled; service ports and raw OpenAPI JSON must remain private. The Swagger Service has no Gateway route and should be stopped after testing.
- Public catalog reads and the signed payment-provider webhook are unauthenticated. Customer and staff APIs require `Authorization: Bearer <accessToken>`.
- Auth login/registration return token data in a JSON response (`accessToken`, `tokenType`, `expiresIn`, `refreshToken`, roles, and permissions). The current implementation does not set the HttpOnly cookies described in the target design; frontend token storage and CSRF strategy need a deliberate security decision before production.
- Response envelopes differ by service: auth and user responses may be direct objects, while catalog/cart/order/payment responses generally use a `data` envelope. Use each service's OpenAPI definition rather than assuming one global response shape.
- Send an `Idempotency-Key` for checkout, payment initiation, and refund requests where indicated. Treat `401` as an expired/invalid session, `403` as insufficient permission, `404` as absent or non-owned data, and `409` as a state/idempotency conflict.

## Actors and screens

| Actor | Typical screens | Backend boundary |
|---|---|---|
| Visitor | Home, catalog, product detail, sign in, create account | Public product reads; auth register/login |
| Customer (`ROLE_USER`) | Account/profile, addresses, cart, checkout, order history/detail | Own profile, addresses, cart, and orders only |
| Administrator (`ROLE_ADMIN`) | Customer search/status, catalog/inventory operations, order operations | Explicit permission checks in the owning service |
| Specialist staff | Catalog, inventory, order support, finance/refunds, access administration | Role plus specific permission; never assume a role label alone grants access |

Local test accounts exist for all ten fixture roles, but they are synthetic. Specialist-role assignments are test fixtures and should not be used to infer production staff provisioning policy.

## 1. Account creation, login, and session

### Create a customer account

1. Visitor submits email and password.
2. Frontend calls `POST /api/v1/auth/register` with `{"email":"...","password":"..."}`.
3. Auth service creates a customer account with `ROLE_USER`; public registration does not accept a role or account status.
4. On success, the response contains authentication token fields. Continue to the signed-in customer experience or show the API error.

There is no admin account-creation endpoint. Staff identities must be provisioned through a controlled process. Email verification and password-reset flows are not implemented in the current auth API.

### Sign in and session actions

| Action | Gateway API | Notes |
|---|---|---|
| Sign in | `POST /api/v1/auth/login` with email/password | Same endpoint for customers and staff. Use server-returned roles/permissions to choose UI navigation; the backend remains authoritative. |
| Current identity | `GET /api/v1/auth/me` | Returns user ID, email, account status, roles, and permissions. |
| Refresh | `POST /api/v1/auth/refresh` with `{"refreshToken":"..."}` | Rotates the single-use refresh token; replace the stored refresh token with the response. |
| Logout | `POST /api/v1/auth/logout` with bearer access token and `{"refreshToken":"..."}` | Revokes the refresh token. Clear all local session state after success. |

Do not infer authorization from a frontend route guard. Every protected operation must handle `401`/`403` from the backend.

## 2. Customer profile and addresses

1. After authentication, load `GET /api/v1/users/me`.
2. Edit the signed-in user's editable fields with `PUT /api/v1/users/me`. Supported fields are `firstName`, `lastName`, `phoneE164`, and `dateOfBirth`; phone numbers use E.164 format and date of birth must be in the past.
3. Load or manage addresses using:
   - `GET /api/v1/users/me/addresses`
   - `GET /api/v1/users/me/addresses/{addressId}`
   - `POST /api/v1/users/me/addresses`
   - `PUT /api/v1/users/me/addresses/{addressId}`
   - `DELETE /api/v1/users/me/addresses/{addressId}`
4. Address payload fields: `addressType`, `recipientName`, `phoneE164`, `addressLine1`, optional `addressLine2`, `locality`, optional `administrativeArea`, `postalCode`, uppercase two-letter `countryCode`, and `defaultAddress`.

The user service derives ownership from the authenticated identity. Do not send a user ID to select whose profile/address is changed. The profile API does not change email/password or grant roles.

## 3. Browse, cart, checkout, and payment

### Browse catalog

- `GET /api/v1/products?page=0&size=20` is public. Optional query fields include `q`, `categoryId`, `minPriceMinor`, `maxPriceMinor`, `available`, `tag`, `sort`, and `direction`.
- Sort is limited to `name`, `price`, `createdAt`, or `id`; page size is at most 100.
- `GET /api/v1/products/{id}` reads an active product and variants.
- `GET /api/v1/products/variants/{variantId}` reads current active variant data used for checkout.

### Manage the cart

| Action | Gateway API |
|---|---|
| Read own cart | `GET /api/v1/cart` |
| Add/replace a quantity | `POST /api/v1/cart/items` with `{"variantId":8900001,"quantity":2}` |
| Set quantity | `PUT /api/v1/cart/items/{variantId}` with `{"quantity":2}` |
| Remove one item | `DELETE /api/v1/cart/items/{variantId}` |

Cart rows store variant IDs and quantities; they are not authoritative price or stock records. The order service re-reads current product/variant data during checkout.

### Checkout

1. Frontend displays current cart lines and a selectable owned shipping address.
2. Submit `POST /api/v1/orders` with bearer token, `Idempotency-Key`, and `{"shippingAddressId":<ownedAddressId>}`.
3. Order service revalidates the cart, address, current prices, and inventory. The client must not calculate or submit the authoritative order total.
4. A new successful checkout returns `201 Created` with a `CONFIRMED` order after inventory is reserved. Repeating the same key/request returns the existing result; using the same key for a different request conflicts.
5. Read order history with `GET /api/v1/orders`; read detail with `GET /api/v1/orders/{orderId}`. Customers can request cancellation through `POST /api/v1/orders/{orderId}/cancel` only when the order state permits it.

**Known checkout gap:** current checkout does not empty the cart. A verified paid order still left its original cart items available on `GET /api/v1/cart`. The cart API currently supports per-item deletion, not a clear-cart operation. Do not make the post-purchase UI assume that the backend cleared the cart; resolve this backend behavior before shipping the final checkout UX.

### Payment and asynchronous outcome

1. Start a payment with `POST /api/v1/payments`, `Idempotency-Key`, and `{"orderId":<orderId>}`.
2. Treat the response as a pending payment, not a completed purchase. Only payment-service state transitions driven by a verified provider webhook/reconciliation update the outcome.
3. Poll or refresh `GET /api/v1/payments/{paymentId}` and `GET /api/v1/orders/{orderId}` as appropriate. In the verified mock flow, a captured payment became `CAPTURED` and the order became `PAID`.
4. The provider sends `POST /api/v1/webhooks/mock` to the Gateway with `X-Mock-Signature`. This is a provider/backend integration, not a browser action; never place the webhook secret in frontend code.
5. Finance staff can create a refund request at `POST /api/v1/payments/{paymentId}/refunds` with `Idempotency-Key`, `{"amountMinor":...,"reason":"..."}`. A `PENDING` refund request is not proof that the provider executed the refund.

## 4. Administrator and staff journeys

Admin login uses the same `POST /api/v1/auth/login` and `GET /api/v1/auth/me` endpoints. Show admin navigation only when the server-returned permissions support it, while still handling backend denials.

### Customer account operations

- Search: `GET /api/v1/admin/users?emailPrefix=<prefix>&status=<ACTIVE|DISABLED>&page=0&size=20`; requires `customers.read.limited`.
- Activate/deactivate: `PATCH /api/v1/admin/users/{userId}/status` with `{"status":"DISABLED","reason":"..."}`; requires `customers.deactivate`. The service audits the change and deactivation revokes active refresh tokens.
- Role assignment review: `GET /api/v1/admin/users/{userId}/roles`; assign with `POST /api/v1/admin/users/{userId}/roles` and revoke with `DELETE /api/v1/admin/users/{userId}/roles/{roleCode}?reason=...`. These require `access.roles.assign`; the target account must be active, the actor cannot change their own roles, the role must be assignable, a reason is audited, and staff-role grants are limited to 90 days.

These are account-management actions, not profile editing on behalf of the customer. Passwords, token hashes, and provider credentials are not exposed.

### Orders

- Search: `GET /api/v1/admin/orders?status=<status>&userId=<id>&orderNumber=<number>&page=0&size=20`; requires `orders.read.any`.
- Read details/history: `GET /api/v1/admin/orders/{orderId}`; requires `orders.read.any`.
- Transition: `PATCH /api/v1/admin/orders/{orderId}/status` with `{"status":"<allowedStatus>","reason":"..."}`; requires `orders.transition`. The order service rejects invalid lifecycle transitions and payment/cancellation statuses controlled by their workflows.
- Cancel: `POST /api/v1/admin/orders/{orderId}/cancel` (optional reason body); requires `orders.cancel.any` and is limited to eligible unshipped states.

### Catalog and inventory

- Draft product create: `POST /api/v1/products`; update: `PUT /api/v1/products/{id}`; activate/deactivate: `PATCH /api/v1/products/{id}/activation` with `{"active":true|false}`. These require `catalog.manage`.
- Read inventory: `GET /api/v1/inventory/variants/{variantId}`; requires `inventory.read`.
- Adjust on-hand stock/threshold: `PATCH /api/v1/inventory/variants/{variantId}` with adjustment fields such as `delta` and `lowStockThreshold`; requires `inventory.adjust`.
- Inventory reservation is part of checkout orchestration. Staff tools must not bypass the order/inventory transition rules.

### Finance

- Read payment status using `GET /api/v1/payments/{paymentId}` with `payments.read` or the customer's own-order entitlement.
- Create refund requests using the refund endpoint above; requires `ROLE_FINANCE` and `refunds.request`. Refund completion/approval must be represented as a separate outcome; the request endpoint alone does not execute a provider refund.

## 5. Service boundaries and frontend routing

| Public path family | Gateway target | Owner |
|---|---|---|
| `/api/v1/auth/**`, `/api/v1/admin/users/**` | Auth service (`8081`) | Authentication and access administration |
| `/api/v1/users/**` | User service (`8082`) | Profiles and addresses |
| `/api/v1/products/**`, `/api/v1/inventory/**` | Product service (`8083`) | Catalog and inventory |
| `/api/v1/cart/**` | Cart service (`8084`) | Customer cart |
| `/api/v1/orders/**`, `/api/v1/admin/orders/**` | Order service (`8085`) | Checkout and order lifecycle |
| `/api/v1/payments/**`, `/api/v1/webhooks/**` | Payment service (`8086`) | Payments, refund requests, signed callbacks |

Service-to-service calls are internal and bypass the public gateway: order calls cart, product, and user APIs during checkout; payment calls order for payment context/status; order calls product inventory reservation/commit/release operations. Internal endpoints must not be exposed as browser routes.

## 6. Current frontend-planning gaps

- Cart clearing after successful checkout is not implemented.
- Auth currently returns access/refresh tokens in JSON; secure browser storage, cookie/CSRF policy, refresh-on-expiry, and token-loss behavior need a production decision.
- Email verification and password reset endpoints are not implemented.
- Live evidence does not cover all mutation routes, all role combinations, cancellation/transition paths, refund completion, notification delivery, or failure compensation. See the [test report](../testing/FINAL-TEST-REPORT.md).
- Production MFA, rate-limit policy, provider integration, and deployment secrets/configuration are outside the verified local flow.

