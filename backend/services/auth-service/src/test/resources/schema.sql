CREATE TABLE users (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    email VARCHAR(254) NOT NULL,
    email_normalized VARCHAR(254) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    account_status VARCHAR(20) NOT NULL DEFAULT 'PENDING_VERIFICATION',
    failed_login_attempts SMALLINT NOT NULL DEFAULT 0,
    locked_until TIMESTAMP NULL,
    last_login_at TIMESTAMP NULL,
    password_changed_at TIMESTAMP NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE roles (
    id SMALLINT AUTO_INCREMENT PRIMARY KEY,
    role_code VARCHAR(40) NOT NULL UNIQUE,
    description VARCHAR(160) NOT NULL,
    is_assignable BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE permissions (
    id SMALLINT AUTO_INCREMENT PRIMARY KEY,
    permission_code VARCHAR(100) NOT NULL UNIQUE,
    description VARCHAR(255) NOT NULL,
    permission_group VARCHAR(40) NOT NULL,
    is_sensitive BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE role_permissions (
    role_id SMALLINT NOT NULL,
    permission_id SMALLINT NOT NULL,
    granted_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (role_id, permission_id),
    FOREIGN KEY (role_id) REFERENCES roles(id),
    FOREIGN KEY (permission_id) REFERENCES permissions(id)
);

CREATE TABLE user_roles (
    user_id BIGINT NOT NULL,
    role_id SMALLINT NOT NULL,
    assigned_by_user_id BIGINT NULL,
    assigned_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at TIMESTAMP NULL,
    PRIMARY KEY (user_id, role_id),
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    FOREIGN KEY (role_id) REFERENCES roles(id),
    FOREIGN KEY (assigned_by_user_id) REFERENCES users(id) ON DELETE SET NULL
);

CREATE TABLE user_role_audit (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    subject_user_id BIGINT NOT NULL,
    actor_user_id BIGINT NULL,
    role_id SMALLINT NOT NULL,
    event_action VARCHAR(16) NOT NULL,
    reason VARCHAR(500),
    request_id VARCHAR(64),
    occurred_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (role_id) REFERENCES roles(id)
);

CREATE TABLE user_account_audit (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    subject_user_id BIGINT NOT NULL,
    actor_user_id BIGINT NOT NULL,
    previous_status VARCHAR(20) NOT NULL,
    new_status VARCHAR(20) NOT NULL,
    reason VARCHAR(500) NOT NULL,
    request_id VARCHAR(64),
    occurred_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (subject_user_id) REFERENCES users(id),
    FOREIGN KEY (actor_user_id) REFERENCES users(id)
);

CREATE TABLE refresh_tokens (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    token_hash BINARY(32) NOT NULL UNIQUE,
    expires_at TIMESTAMP NOT NULL,
    revoked_at TIMESTAMP NULL,
    replaced_by_token_id BIGINT NULL,
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
    FOREIGN KEY (replaced_by_token_id) REFERENCES refresh_tokens(id) ON DELETE SET NULL
);

INSERT INTO roles (id, role_code, description, is_assignable) VALUES
    (1, 'ROLE_USER', 'Standard customer account', TRUE),
    (2, 'ROLE_ADMIN', 'ShopCentral administrator', TRUE),
    (3, 'ROLE_SUPPORT', 'Inactive specialist role', FALSE),
    (4, 'ROLE_ACCESS_ADMIN', 'Restricted access administrator', FALSE);
INSERT INTO permissions (id, permission_code, description, permission_group) VALUES
    (1, 'profile.read.own', 'Read own profile', 'profile'),
    (2, 'orders.read.own', 'Read own orders', 'orders'),
    (3, 'access.roles.assign', 'Assign allow-listed roles', 'access'),
    (4, 'customers.read.limited', 'Read limited account data', 'customers'),
    (5, 'customers.deactivate', 'Disable accounts', 'customers');
INSERT INTO role_permissions (role_id, permission_id) VALUES
    (1, 1), (1, 2), (2, 4), (2, 5), (4, 3);
