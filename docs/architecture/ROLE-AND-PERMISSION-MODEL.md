# ShopCentral Role and Permission Model

## 1. Executive recommendation

Use **role-based access control (RBAC) with fine-grained permissions**, plus resource ownership checks. Keep customer roles simple; split internal staff permissions by job. Do not treat “authenticated” as “authorized,” and do not give every employee a full administrator role.

The V1/V2 database currently makes only two role codes assignable:

- `ROLE_USER`: customer account (the UI may label this **Customer**).
- `ROLE_ADMIN`: trusted full store administrator for a small, tightly controlled initial team.

`V1` introduced these two roles. `V2` adds the permission catalog, grants, audit trail, and specialist role definitions with `is_assignable = FALSE`. The backend scope has now been expanded to implement the specialist role checks and include three local test accounts for every catalog role. Keep specialist roles non-assignable until their least-privilege service checks, controlled assignment process, and negative authorization tests are implemented; enable them only through a forward migration after those release gates pass. Treat `ROLE_ADMIN` as a temporary coarse-grained role, not the long-term permission model.

Do not create a separate role-management microservice for MVP. Auth-service owns users, role assignments, and the permission catalog. Each business service remains responsible for enforcing permissions on the resources it owns.

## 2. Research: patterns in established commerce platforms

The implementation details differ, but the reviewed platforms share a clear principle: customer access is distinct from staff access, and staff access is divided by business function.

| Platform/documentation | Documented approach | Useful ShopCentral lesson |
|---|---|---|
| [Shopify user roles](https://help.shopify.com/en/manual/your-account/users/roles) | Roles represent staff jobs and bundle granular permissions; a user can receive multiple roles whose permissions accumulate. | Define roles by job and reuse a permission catalog instead of hard-coding every employee as admin. |
| [Shopify predefined roles](https://help.shopify.com/en/manual/your-account/users/roles/predefined-roles) | Examples include Customer support, Merchandiser, Marketer, and Store manager, with access limited to relevant store areas. | Separate product/content work from customer support and broad store administration. |
| [Shopify custom role examples](https://help.shopify.com/en/manual/your-account/users/roles/role-examples) | Warehouse/fulfillment needs orders and inventory but not finance/customer permissions; finance can view/export financial data without editing products or orders. | Least privilege and separation of duties matter even inside a small commerce business. |
| [WooCommerce roles and capabilities](https://woocommerce.com/document/roles-capabilities/) | Distinguishes Customer, Shop Manager, and Administrator. Customers manage their own account/orders; Shop Managers manage store operations without full site-administrator access. | Keep customer self-service separate from staff operations and avoid granting platform-level administration for routine commerce work. |
| [Adobe Commerce user roles](https://experienceleague.adobe.com/en/docs/commerce-admin/systems/user-accounts/permissions-user-roles) | Administrators create roles and select individual resources; restricted roles can be scoped, and access to the permissions-management area must be withheld from restricted users. | Role administration itself is privileged; fine-grained resources and explicit scopes prevent self-escalation. |
| [OWASP Authorization Cheat Sheet](https://cheatsheetseries.owasp.org/cheatsheets/Authorization_Cheat_Sheet.html) | Recommends least privilege, default deny, explicit access decisions, and authorization tests. | Enforce permissions server-side on each request and resource, not only in the UI or gateway. |
| [Spring Security request authorization](https://docs.spring.io/spring-security/reference/servlet/authorization/authorize-http-requests.html) | Supports explicit request-level authorization rules and authority-based access decisions. | Map stable ShopCentral permission codes to Spring authorities and protect both routes and business methods. |

These are examples, not standards requiring ShopCentral to copy any platform's exact role names. The role model below adapts the repeated patterns to ShopCentral's single-store MVP and stated services.

### 2.1 ShopCentral system actors

An actor is any person or system that initiates or participates in a flow. Only some actors are authenticated through ShopCentral's human account system.

| Actor | Human/non-human | Authentication | Authorization model |
|---|---|---|---|
| Visitor | Human | No account/session | Public catalog, registration, login, and password-reset initiation only |
| Customer | Human | ShopCentral account (`ROLE_USER`) | Own-resource permissions and ownership checks |
| Store administrator | Human | ShopCentral staff account (`ROLE_ADMIN`) | MVP-approved administrative permissions; no implicit permission-catalog editing |
| Specialist store staff | Human | ShopCentral staff account | Backend target: allow-listed job role such as catalog, fulfillment, order support, finance, or analyst; assign only after service checks are implemented |
| Platform operator / DBA | Human workforce user | Organization IAM, privileged access management, or database identity | Infrastructure/database duties outside customer RBAC; audited and separate from app accounts |
| Service workload | Non-human | Workload identity, mTLS, or scoped service credential | Service/API/topic permissions only; never receives human roles |
| Payment provider | External system | Provider API credentials and signed webhooks | Provider-specific integration trust; no ShopCentral human role |
| Email/SMS provider | External system | Provider API credentials | Notification delivery only; no ShopCentral user role |

### 2.2 How RBAC supports the stated requirements

| Requirement area | How roles/permissions help |
|---|---|
| `AUTH-009` and `ADMIN-001` | Distinguishes customers from administrators and protects every admin endpoint server-side. |
| `AUTH-011` / `SEC-005` / `SEC-006` | Converts broad role names into explicit capabilities, with default-deny enforcement and service-level checks. |
| `AUTH-012` | Prevents a public registration flow or mass-assignment bug from creating privileged accounts. |
| `PROD-001` / `ADMIN-002` | Grants catalog mutation to approved merchandising/admin roles without granting customer-data or payment access. |
| `INV-001`–`INV-006` | Gives inventory adjustments/reservations to the owning service and approved staff only; every adjustment can be attributed. |
| `CART-*`, `ORDER-005`, `ORDER-007` | Combines `*.own` permissions with resource ownership and lifecycle rules, preventing horizontal access to another customer's data. |
| `USER-004` / `ADMIN-004` | Restricts account search/deactivation to approved staff and records who performed the action. |
| `PAY-004`–`PAY-008` | Separates payment provider state and refund capabilities; customer/admin roles cannot forge provider outcomes. |
| `ADMIN-005` | Allows a read-only analytics role to view approved aggregates without giving it mutation rights or unnecessary PII. |
| `AUTH-013` / `SEC-014` | Provides an auditable record of staff role grants, revocations, and high-impact operations. |
| `AUTH-016` | Keeps service credentials and external provider identities separate from human roles and limits their lateral access. |

## 3. ShopCentral role catalogue

### 3.1 Customer roles

| Role | Stage | Allowed work |
|---|---|---|
| Visitor | MVP | Browse active catalog, register, request password reset |
| `ROLE_USER` / Customer | MVP | Manage own profile, addresses, cart, checkout, and own orders; cancel an order only when the lifecycle permits |

All public registrations receive `ROLE_USER` on the server. A request body, query parameter, or frontend selection must never assign a staff role.

### 3.2 Staff roles

| Proposed role code | Display name | Intended permissions | Stage |
|---|---|---|---|
| `ROLE_ADMIN` | Store administrator | Broad approved store operations; reserved for a very small trusted team. Staff-role assignment and permission-catalog editing are not implied | MVP, temporary coarse role |
| `ROLE_CATALOG_MANAGER` | Catalog manager / merchandiser | Read/write products, categories, tags, variants, and product media; no customer administration, refunds, or role assignment | Backend milestone, after checks |
| `ROLE_INVENTORY_MANAGER` | Inventory / fulfillment operator | Read products and orders needed to fulfill them; adjust inventory, reserve/release stock, and apply permitted fulfillment transitions; no financial settings or role administration | Backend milestone, after checks |
| `ROLE_ORDER_MANAGER` | Order operations | Search orders, view necessary customer/shipping details, and apply allowed order transitions; no catalog administration or arbitrary payment-state changes | Backend milestone, after checks |
| `ROLE_CUSTOMER_SUPPORT` | Customer support | Search customer/order data needed for support, with PII minimized; assist with permitted cancellation/resend actions; no password/token access, role management, or refund approval | Backend milestone, after checks |
| `ROLE_FINANCE` | Finance / refunds | View payment/order financial records and request refunds; approval is separately granted and governed; no product editing or account-role assignment | Backend milestone, after checks |
| `ROLE_ANALYST_READ_ONLY` | Read-only analyst | Read approved aggregated metrics and reports; no mutation endpoints or unnecessary customer PII | Backend milestone, after checks |
| `ROLE_ACCESS_ADMIN` | Access administrator | Invite/deactivate staff and assign only approved non-privileged roles; cannot grant its own role or change permission definitions | Backend milestone, after assignment controls |
| `ROLE_STORE_OWNER` | Store owner | Highest business authority for the single store, including assigning store administrators | Backend test identity; enable operational powers only with an owner lifecycle and explicit policy |

`ROLE_STORE_OWNER` is a business role, not the same as a platform operator. Infrastructure operators and service accounts are separate identities with infrastructure/workload privileges; do not model them as customer or store staff roles. The local fixture will include this role because the approved test-data request covers every catalog role; production activation remains gated on an owner lifecycle and its authorization tests.

### 3.3 Role selection policy

- Start with `ROLE_USER` and a very small number of `ROLE_ADMIN` accounts.
- Implement specialist-role checks and permissions in the backend milestone; do not keep expanding the broad admin group.
- Avoid creating a role for every individual or temporary task. Compose work from stable permissions and assign more than one role only when a person genuinely performs multiple jobs.
- Do not use a role hierarchy that silently gives every higher-level role every lower-level capability. Explicitly list each role's grants.
- In the single-store MVP, roles are global to ShopCentral. If stores, legal entities, or warehouses become separately administered, add explicit role-assignment scopes (for example `store_id` or `location_id`) and include the scope in every authorization decision. Multi-tenancy is currently out of scope.

## 4. Permission catalogue

Permissions should represent a stable action on a resource. Use explicit codes, for example:

| Permission | Meaning |
|---|---|
| `catalog.read` | Read active catalog data |
| `catalog.manage` | Create/update/activate/deactivate products, categories, variants, tags, and media |
| `inventory.read` | Read stock and reservation state |
| `inventory.adjust` | Make an audited stock adjustment |
| `inventory.reserve` | Create/commit/release checkout reservations |
| `cart.read.own`, `cart.manage.own` | Read or mutate only the authenticated user's cart |
| `orders.read.own`, `orders.read.any` | Read own orders or permitted all-order searches |
| `orders.transition` | Apply an allowed order state transition |
| `orders.cancel.own`, `orders.cancel.any` | Request cancellation subject to lifecycle rules |
| `customers.read.limited` | Read the minimum customer fields needed for support |
| `customers.deactivate` | Deactivate/re-enable an account when policy permits |
| `payments.read` | Read payment status and redacted transaction references |
| `refunds.request`, `refunds.approve` | Request or approve a refund under limits, audit, and separation-of-duties policy |
| `analytics.read` | Read approved operational/sales metrics |
| `access.roles.assign` | Assign roles from an allow-list; never edit permission definitions |
| `access.permissions.manage` | Change the permission catalog/grants; reserved for an exceptional break-glass path |

Ownership is an additional condition, not a permission shortcut. `orders.read.own` still requires `order.user_id == authenticated subject`; `orders.read.any` does not. Sensitive actions may also require record state, amount limits, step-up authentication, or dual approval.

The V2 migration seeds these initial grants. Service code must still implement and test the corresponding checks before a permission is treated as enforced:

| Role | Example grants |
|---|---|
| `ROLE_USER` | `profile.read.own`, `profile.manage.own`, `addresses.manage.own`, `catalog.read`, `cart.read.own`, `cart.manage.own`, `orders.read.own`, `orders.cancel.own` |
| `ROLE_CATALOG_MANAGER` | `catalog.read`, `catalog.manage` |
| `ROLE_INVENTORY_MANAGER` | `catalog.read`, `inventory.read`, `inventory.adjust`, `inventory.reserve`, limited fulfillment transition permission |
| `ROLE_ORDER_MANAGER` | `orders.read.any`, `orders.transition`, `customers.read.limited` |
| `ROLE_CUSTOMER_SUPPORT` | `orders.read.any` (restricted fields), `customers.read.limited`, narrowly scoped customer assistance actions |
| `ROLE_FINANCE` | `orders.read.any` (financial fields), `payments.read`, `refunds.request` |
| `ROLE_ANALYST_READ_ONLY` | `analytics.read` |
| `ROLE_ACCESS_ADMIN` | `access.roles.assign` for allow-listed roles only |
| `ROLE_ADMIN` | Catalog/inventory/order/customer administration, redacted `payments.read`, `refunds.approve`, and analytics; no role-assignment or permission-catalog editing |
| `ROLE_STORE_OWNER` | Local test identity; enable operational grants only after an owner lifecycle is defined |

The V2 migration deliberately does not grant `refunds.request` and `refunds.approve` to the same role. Runtime code must also reject approval by the same human who requested the refund where separation of duties is required. Do not let a role with `access.roles.assign` assign `ROLE_ADMIN`, `ROLE_STORE_OWNER`, or `access.permissions.manage`.

## 5. How role management works

### Assignment lifecycle

1. **Create account:** Registration creates a pending/active customer account and assigns only `ROLE_USER`. Staff accounts should be invited by an authorized administrator; do not expose public staff registration.
2. **Grant staff access:** Public/admin UI role assignment is not exposed. Staff grants/revokes use a controlled, audited bootstrap/operator process. Once role administration is implemented, an authorized access administrator selects a predefined role; the server verifies `is_assignable`, the actor's allow-list, and target eligibility.
3. **Record grant:** Auth-service records grantor, grantee, role, time, reason/ticket, optional expiry, and scope. Role changes are auditable.
4. **Authenticate:** Auth-service issues a short-lived signed token with stable subject, issuer, audience, expiry, and the minimum authorization claims needed by services. The browser does not choose role claims.
5. **Authorize each request:** Gateway performs perimeter checks; the owning service verifies signature/claims and applies permission plus ownership/state checks. Every service denies by default.
6. **Change/revoke role:** Auth-service revokes refresh sessions, increments an authorization version, and publishes an authorization-change event. Services invalidate any cached authorization context. Privileged operations must not rely on stale role data beyond the agreed short token/cache window.
7. **Deactivate user:** Auth-service disables the account, revokes sessions, and emits an event. Business services reject subsequent actions even if an old UI session remains.
8. **Review access:** Periodically review staff roles, expire temporary access, remove access on termination, and alert on high-risk role grants.

### Data model evolution

The V1 migration defines `roles` and `user_roles`, and seeds `ROLE_USER` and `ROLE_ADMIN`. The V2 migration adds:

- `permissions(permission_code UNIQUE, description, permission_group, is_sensitive)`
- `role_permissions(role_id, permission_id)` with a composite primary key
- `roles.is_assignable` so planned roles can exist in the catalog without being assignable before their authorization checks are released
- `user_roles.assigned_by_user_id` and optional `expires_at`
- `user_role_audit` records for grants, revocations, expirations, and assignments baselined during migration

`user_role_audit` keeps subject/actor IDs as audit identifiers rather than cascading foreign keys, so account deletion cannot erase the assignment trail. The application must write the active `user_roles` change and its audit event in one `auth_schema` transaction. Seed permission codes and fixed role grants through reviewed migrations; runtime users must not edit the permission catalog. Never edit an applied V1/V2 migration.

### Enforcement in Spring services

- Map permissions to Spring Security authorities (for example `catalog.manage`) and protect HTTP routes and service methods; method-level enforcement protects internal calls that bypass a public route.
- Validate the authenticated subject, role/permission, resource ownership, current resource state, and optional scope together.
- Keep authorization policies centralized as reviewed code/configuration and stored role grants; do not trust a role name by itself as a complete resource decision.
- For JWT permission claims, keep access-token lifetime bounded (no more than 15 minutes under the requirements). Role revocation invalidates refresh sessions; the requirements bound stale access by token expiry. If faster revocation is needed, implement an authorization-version check or revocation mechanism before promising immediate invalidation.
- Service-to-service identities use separate workload credentials and topic/API permissions. They do not receive `ROLE_ADMIN`.
- Log actor, action, target, result, timestamp, and correlation ID for role/permission changes. Never log tokens or secrets.

## 6. ShopCentral responsibility matrix

| Operation | Customer | Catalog Manager | Fulfillment / Inventory | Order Manager | Support | Finance | Store Admin |
|---|---:|---:|---:|---:|---:|---:|---:|
| Browse active catalog | Yes | Yes | Yes | Yes | Yes | Yes | Yes |
| Edit products/categories/variants | No | Yes | No | No | No | No | Yes |
| Adjust inventory | No | No | Yes | No | No | No | Yes |
| Manage own cart/addresses | Own only | No | No | No | No | No | Only if separately authorized |
| Read orders | Own only | No | Fulfillment subset | All needed | Support subset | Financial subset | Yes, audited |
| Transition/fulfill orders | Own cancellation policy only | No | Fulfillment states | Allowed states | Narrow support actions | No | Allowed states |
| Read customer PII | Own only | No | Shipping subset | Minimum required | Masked/minimum required | No by default | Minimum required |
| Request/approve refunds | No | No | No | No by default | Request only if policy permits | Per explicit grant/limits | Per explicit grant/limits |
| Assign staff roles | No | No | No | No | No | No | Not inherent in `ROLE_ADMIN`; future access admin only, via allow-list |
| Change permission definitions | No | No | No | No | No | No | Break-glass only |

`ROLE_ADMIN` should not automatically bypass payment-provider truth, order lifecycle validation, audit, or customer data minimization. A staff UI may hide unavailable actions for usability, but each API operation still enforces the matrix.

## 7. Required security tests

- New registration cannot choose or later self-assign a staff role.
- A customer cannot view or mutate another user's cart, profile, address, or order, even by changing resource IDs.
- A catalog role cannot change order/payment/customer-access state.
- A fulfillment role cannot change catalog price or view unnecessary payment/customer fields.
- A support role cannot view password hashes/tokens or perform a refund approval.
- A role manager cannot grant itself or another user a role/permission beyond its allow-list.
- Revoked/deactivated staff credentials stop authorizing within the documented revocation window.
- An unknown permission or role is denied by default.
- Role grants, revocations, deactivations, and high-risk actions are attributed to an actor in audit records.

## 8. Sources

Official documentation reviewed on **2026-12-05**:

1. Shopify, [User roles](https://help.shopify.com/en/manual/your-account/users/roles)
2. Shopify, [Predefined roles](https://help.shopify.com/en/manual/your-account/users/roles/predefined-roles)
3. Shopify, [Custom role examples](https://help.shopify.com/en/manual/your-account/users/roles/role-examples)
4. Shopify, [Permissions for user roles](https://help.shopify.com/en/manual/your-account/users/roles/permissions)
5. WooCommerce, [Roles and capabilities](https://woocommerce.com/document/roles-capabilities/)
6. Adobe Commerce, [User roles](https://experienceleague.adobe.com/en/docs/commerce-admin/systems/user-accounts/permissions-user-roles)
7. OWASP, [Authorization Cheat Sheet](https://cheatsheetseries.owasp.org/cheatsheets/Authorization_Cheat_Sheet.html)
8. Spring Security, [Authorize HttpServletRequests](https://docs.spring.io/spring-security/reference/servlet/authorization/authorize-http-requests.html)
