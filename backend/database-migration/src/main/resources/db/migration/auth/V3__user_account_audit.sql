CREATE TABLE user_account_audit (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    subject_user_id BIGINT UNSIGNED NOT NULL,
    actor_user_id BIGINT UNSIGNED NOT NULL,
    previous_status VARCHAR(20) NOT NULL,
    new_status VARCHAR(20) NOT NULL,
    reason VARCHAR(500) NOT NULL,
    request_id VARCHAR(64) NULL,
    occurred_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    KEY ix_user_account_audit_subject_time (subject_user_id, occurred_at),
    KEY ix_user_account_audit_actor_time (actor_user_id, occurred_at),
    CONSTRAINT ck_user_account_audit_previous_status
        CHECK (previous_status IN ('PENDING_VERIFICATION', 'ACTIVE', 'LOCKED', 'DISABLED')),
    CONSTRAINT ck_user_account_audit_new_status
        CHECK (new_status IN ('PENDING_VERIFICATION', 'ACTIVE', 'LOCKED', 'DISABLED')),
    CONSTRAINT fk_user_account_audit_subject
        FOREIGN KEY (subject_user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_user_account_audit_actor
        FOREIGN KEY (actor_user_id) REFERENCES users (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
