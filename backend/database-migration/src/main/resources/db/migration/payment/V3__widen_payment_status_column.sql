ALTER TABLE payment_transactions
    MODIFY COLUMN transaction_status VARCHAR(24) NOT NULL DEFAULT 'PENDING';
