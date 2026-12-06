ALTER TABLE payment_transactions
    ADD COLUMN active_order_id BIGINT UNSIGNED
        GENERATED ALWAYS AS (
            CASE
                WHEN transaction_status IN ('PENDING', 'AUTHORIZED', 'CAPTURED', 'PARTIALLY_REFUNDED')
                    THEN order_id
                ELSE NULL
            END
        ) STORED,
    ADD UNIQUE KEY uq_payment_transactions_one_active_order (active_order_id);
