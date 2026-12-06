ALTER TABLE roles
    ADD COLUMN is_assignable BOOLEAN NOT NULL DEFAULT TRUE AFTER description;

CREATE TABLE permissions (
    id SMALLINT UNSIGNED NOT NULL AUTO_INCREMENT,
    permission_code VARCHAR(100) NOT NULL,
    description VARCHAR(255) NOT NULL,
    permission_group VARCHAR(40) NOT NULL,
    is_sensitive BOOLEAN NOT NULL DEFAULT FALSE,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uq_permissions_code (permission_code),
    KEY ix_permissions_group (permission_group),
    CONSTRAINT ck_permissions_code CHECK (permission_code REGEXP '^[a-z][a-z0-9]*([.][a-z0-9]+)+$')
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE role_permissions (
    role_id SMALLINT UNSIGNED NOT NULL,
    permission_id SMALLINT UNSIGNED NOT NULL,
    granted_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (role_id, permission_id),
    KEY ix_role_permissions_permission_role (permission_id, role_id),
    CONSTRAINT fk_role_permissions_role FOREIGN KEY (role_id) REFERENCES roles (id) ON DELETE CASCADE,
    CONSTRAINT fk_role_permissions_permission FOREIGN KEY (permission_id) REFERENCES permissions (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

ALTER TABLE user_roles
    ADD COLUMN assigned_by_user_id BIGINT UNSIGNED NULL AFTER role_id,
    ADD COLUMN expires_at DATETIME(6) NULL AFTER assigned_at,
    ADD KEY ix_user_roles_expiry (expires_at),
    ADD CONSTRAINT fk_user_roles_assigned_by FOREIGN KEY (assigned_by_user_id) REFERENCES users (id) ON DELETE SET NULL;

CREATE TABLE user_role_audit (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    subject_user_id BIGINT UNSIGNED NOT NULL,
    actor_user_id BIGINT UNSIGNED NULL,
    role_id SMALLINT UNSIGNED NOT NULL,
    event_action VARCHAR(16) NOT NULL,
    reason VARCHAR(500) NULL,
    request_id VARCHAR(64) NULL,
    occurred_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    KEY ix_user_role_audit_subject_time (subject_user_id, occurred_at),
    KEY ix_user_role_audit_actor_time (actor_user_id, occurred_at),
    KEY ix_user_role_audit_role_action_time (role_id, event_action, occurred_at),
    CONSTRAINT ck_user_role_audit_action CHECK (event_action IN ('GRANTED', 'REVOKED', 'EXPIRED', 'BASELINED')),
    CONSTRAINT fk_user_role_audit_role FOREIGN KEY (role_id) REFERENCES roles (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

INSERT IGNORE INTO roles (role_code, description, is_assignable)
VALUES
    ('ROLE_CATALOG_MANAGER', 'Catalog manager; inactive until specialist RBAC is enabled', FALSE),
    ('ROLE_INVENTORY_MANAGER', 'Inventory and fulfillment operator; inactive until specialist RBAC is enabled', FALSE),
    ('ROLE_ORDER_MANAGER', 'Order operations; inactive until specialist RBAC is enabled', FALSE),
    ('ROLE_CUSTOMER_SUPPORT', 'Customer support; inactive until specialist RBAC is enabled', FALSE),
    ('ROLE_FINANCE', 'Finance and refund operations; inactive until specialist RBAC is enabled', FALSE),
    ('ROLE_ANALYST_READ_ONLY', 'Read-only reporting; inactive until specialist RBAC is enabled', FALSE),
    ('ROLE_ACCESS_ADMIN', 'Restricted staff access administrator; inactive until specialist RBAC is enabled', FALSE),
    ('ROLE_STORE_OWNER', 'Store owner; inactive until owner lifecycle is implemented', FALSE);

INSERT INTO permissions (permission_code, description, permission_group, is_sensitive)
VALUES
    ('profile.read.own', 'Read the authenticated users own profile', 'profile', FALSE),
    ('profile.manage.own', 'Update the authenticated users own profile', 'profile', FALSE),
    ('addresses.manage.own', 'Manage the authenticated users own addresses', 'profile', FALSE),
    ('catalog.read', 'Read public active catalog data', 'catalog', FALSE),
    ('catalog.manage', 'Create and manage catalog entities', 'catalog', FALSE),
    ('inventory.read', 'Read inventory and reservation state', 'inventory', FALSE),
    ('inventory.adjust', 'Make an audited inventory adjustment', 'inventory', TRUE),
    ('inventory.reserve', 'Create, commit, or release inventory reservations', 'inventory', TRUE),
    ('cart.read.own', 'Read only the authenticated users own cart', 'cart', FALSE),
    ('cart.manage.own', 'Manage only the authenticated users own cart', 'cart', FALSE),
    ('orders.read.own', 'Read only the authenticated users own orders', 'orders', FALSE),
    ('orders.read.any', 'Search orders across customer accounts', 'orders', TRUE),
    ('orders.transition', 'Apply permitted order status transitions', 'orders', TRUE),
    ('orders.cancel.own', 'Cancel own orders when lifecycle policy permits', 'orders', FALSE),
    ('orders.cancel.any', 'Cancel another users order when policy permits', 'orders', TRUE),
    ('customers.read.limited', 'Read minimum customer data required for an approved task', 'customers', TRUE),
    ('customers.deactivate', 'Deactivate or reactivate customer accounts', 'customers', TRUE),
    ('payments.read', 'Read redacted payment status and references', 'payments', TRUE),
    ('refunds.request', 'Request a refund under business policy', 'payments', TRUE),
    ('refunds.approve', 'Approve a refund under separation-of-duties policy', 'payments', TRUE),
    ('analytics.read', 'Read approved operational and sales metrics', 'analytics', FALSE),
    ('access.roles.assign', 'Assign allow-listed roles to eligible accounts', 'access', TRUE),
    ('access.permissions.manage', 'Change role permission grants; reserved for break-glass administration', 'access', TRUE),
    ('store.settings.manage', 'Manage store-wide settings', 'store', TRUE);

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.permission_code IN (
    'profile.read.own',
    'profile.manage.own',
    'addresses.manage.own',
    'catalog.read',
    'cart.read.own',
    'cart.manage.own',
    'orders.read.own',
    'orders.cancel.own'
)
WHERE r.role_code = 'ROLE_USER';

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.permission_code IN (
    'catalog.read',
    'catalog.manage',
    'inventory.read',
    'inventory.adjust',
    'inventory.reserve',
    'orders.read.any',
    'orders.transition',
    'orders.cancel.any',
    'customers.read.limited',
    'customers.deactivate',
    'payments.read',
    'refunds.approve',
    'analytics.read'
)
WHERE r.role_code = 'ROLE_ADMIN';

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.permission_code IN ('catalog.read', 'catalog.manage')
WHERE r.role_code = 'ROLE_CATALOG_MANAGER';

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.permission_code IN (
    'catalog.read', 'inventory.read', 'inventory.adjust', 'inventory.reserve',
    'orders.read.any', 'orders.transition'
)
WHERE r.role_code = 'ROLE_INVENTORY_MANAGER';

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.permission_code IN (
    'orders.read.any', 'orders.transition', 'customers.read.limited'
)
WHERE r.role_code = 'ROLE_ORDER_MANAGER';

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.permission_code IN (
    'orders.read.any', 'customers.read.limited'
)
WHERE r.role_code = 'ROLE_CUSTOMER_SUPPORT';

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.permission_code IN (
    'orders.read.any', 'payments.read', 'refunds.request'
)
WHERE r.role_code = 'ROLE_FINANCE';

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.permission_code = 'analytics.read'
WHERE r.role_code = 'ROLE_ANALYST_READ_ONLY';

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.permission_code = 'access.roles.assign'
WHERE r.role_code = 'ROLE_ACCESS_ADMIN';

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.permission_code IN (
    'profile.read.own', 'profile.manage.own', 'addresses.manage.own',
    'catalog.read', 'catalog.manage', 'inventory.read', 'inventory.adjust', 'inventory.reserve',
    'cart.read.own', 'cart.manage.own', 'orders.read.own', 'orders.read.any',
    'orders.transition', 'orders.cancel.own', 'orders.cancel.any',
    'customers.read.limited', 'customers.deactivate', 'payments.read',
    'refunds.approve', 'analytics.read',
    'access.roles.assign', 'store.settings.manage'
)
WHERE r.role_code = 'ROLE_STORE_OWNER';

INSERT INTO user_role_audit (subject_user_id, actor_user_id, role_id, event_action, reason, occurred_at)
SELECT ur.user_id, ur.assigned_by_user_id, ur.role_id, 'BASELINED',
       'Existing role assignment recorded during permission-model migration', ur.assigned_at
FROM user_roles ur;
