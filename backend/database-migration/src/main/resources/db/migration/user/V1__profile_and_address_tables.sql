CREATE TABLE user_profiles (
    user_id BIGINT UNSIGNED NOT NULL,
    first_name VARCHAR(100) NULL,
    last_name VARCHAR(100) NULL,
    phone_e164 VARCHAR(16) NULL,
    date_of_birth DATE NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (user_id),
    KEY ix_user_profiles_last_name (last_name, first_name),
    KEY ix_user_profiles_phone (phone_e164)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE user_addresses (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    user_id BIGINT UNSIGNED NOT NULL,
    address_type VARCHAR(16) NOT NULL DEFAULT 'SHIPPING',
    recipient_name VARCHAR(200) NOT NULL,
    phone_e164 VARCHAR(16) NULL,
    address_line_1 VARCHAR(200) NOT NULL,
    address_line_2 VARCHAR(200) NULL,
    locality VARCHAR(120) NOT NULL,
    administrative_area VARCHAR(120) NULL,
    postal_code VARCHAR(32) NOT NULL,
    country_code CHAR(2) NOT NULL,
    is_default BOOLEAN NOT NULL DEFAULT FALSE,
    default_address_type VARCHAR(16) GENERATED ALWAYS AS
        (CASE WHEN is_default THEN address_type ELSE NULL END) STORED,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uq_user_addresses_default (user_id, default_address_type),
    KEY ix_user_addresses_user_type (user_id, address_type),
    CONSTRAINT ck_user_addresses_type CHECK (address_type IN ('SHIPPING', 'BILLING')),
    CONSTRAINT ck_user_addresses_country CHECK (country_code REGEXP '^[A-Z]{2}$'),
    CONSTRAINT fk_user_addresses_profile FOREIGN KEY (user_id) REFERENCES user_profiles (user_id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
