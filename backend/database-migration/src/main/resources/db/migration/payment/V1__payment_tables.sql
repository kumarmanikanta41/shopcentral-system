CREATE TABLE payment_transactions (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    order_id BIGINT UNSIGNED NOT NULL,
    provider_code VARCHAR(24) NOT NULL,
    provider_transaction_id VARCHAR(128) NULL,
    idempotency_key VARCHAR(128) NOT NULL,
    amount_minor BIGINT UNSIGNED NOT NULL,
    currency_code CHAR(3) NOT NULL,
    transaction_status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    failure_code VARCHAR(64) NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uq_payment_transactions_idempotency (idempotency_key),
    UNIQUE KEY uq_payment_provider_transaction (provider_code, provider_transaction_id),
    KEY ix_payment_transactions_order_created (order_id, created_at),
    KEY ix_payment_transactions_status_updated (transaction_status, updated_at),
    CONSTRAINT ck_payment_transactions_provider CHECK (provider_code IN ('MOCK', 'STRIPE', 'PAYPAL')),
    CONSTRAINT ck_payment_transactions_status CHECK (transaction_status IN ('PENDING', 'AUTHORIZED', 'CAPTURED', 'FAILED', 'CANCELLED', 'PARTIALLY_REFUNDED', 'REFUNDED')),
    CONSTRAINT ck_payment_transactions_currency CHECK (currency_code REGEXP '^[A-Z]{3}$')
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE refunds (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    payment_transaction_id BIGINT UNSIGNED NOT NULL,
    provider_refund_id VARCHAR(128) NULL,
    idempotency_key VARCHAR(128) NOT NULL,
    amount_minor BIGINT UNSIGNED NOT NULL,
    refund_status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    reason VARCHAR(500) NULL,
    processed_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uq_refunds_idempotency (idempotency_key),
    UNIQUE KEY uq_refunds_provider_id (payment_transaction_id, provider_refund_id),
    KEY ix_refunds_transaction_created (payment_transaction_id, created_at),
    KEY ix_refunds_status_created (refund_status, created_at),
    CONSTRAINT ck_refunds_amount CHECK (amount_minor > 0),
    CONSTRAINT ck_refunds_status CHECK (refund_status IN ('PENDING', 'SUCCEEDED', 'FAILED', 'CANCELLED')),
    CONSTRAINT fk_refunds_transaction FOREIGN KEY (payment_transaction_id) REFERENCES payment_transactions (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE provider_webhook_events (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    provider_code VARCHAR(24) NOT NULL,
    provider_event_id VARCHAR(160) NOT NULL,
    event_type VARCHAR(100) NOT NULL,
    processing_status VARCHAR(16) NOT NULL DEFAULT 'RECEIVED',
    received_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    processed_at DATETIME(6) NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_provider_webhook_event (provider_code, provider_event_id),
    KEY ix_provider_webhooks_status_received (processing_status, received_at),
    CONSTRAINT ck_provider_webhooks_status CHECK (processing_status IN ('RECEIVED', 'PROCESSED', 'FAILED', 'IGNORED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
