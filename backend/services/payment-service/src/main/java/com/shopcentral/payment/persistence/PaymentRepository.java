package com.shopcentral.payment.persistence;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;

import com.shopcentral.payment.domain.PaymentTransaction;
import com.shopcentral.payment.domain.RefundRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

@Repository
public class PaymentRepository {
    private static final RowMapper<PaymentTransaction> PAYMENT_MAPPER = (rs, row) -> new PaymentTransaction(
            rs.getLong("id"), rs.getLong("order_id"), rs.getString("provider_code"),
            rs.getString("provider_transaction_id"), rs.getString("idempotency_key"),
            rs.getLong("amount_minor"), rs.getString("currency_code"), rs.getString("transaction_status"),
            rs.getString("failure_code"), rs.getTimestamp("created_at").toInstant(),
            rs.getTimestamp("updated_at").toInstant());
    private static final RowMapper<RefundRequest> REFUND_MAPPER = (rs, row) -> {
        Timestamp processedAt = rs.getTimestamp("processed_at");
        return new RefundRequest(rs.getLong("id"), rs.getLong("payment_transaction_id"),
                rs.getString("provider_refund_id"), rs.getString("idempotency_key"), rs.getLong("amount_minor"),
                rs.getString("refund_status"), rs.getString("reason"),
                processedAt == null ? null : processedAt.toInstant(), rs.getTimestamp("created_at").toInstant());
    };

    private final JdbcTemplate jdbc;

    public PaymentRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<PaymentTransaction> findPayment(long id) {
        return queryOne("SELECT * FROM payment_transactions WHERE id = ?", PAYMENT_MAPPER, id);
    }

    public Optional<PaymentTransaction> findPaymentForUpdate(long id) {
        return queryOne("SELECT * FROM payment_transactions WHERE id = ? FOR UPDATE", PAYMENT_MAPPER, id);
    }

    public Optional<PaymentTransaction> findPaymentByIdempotencyKey(String key) {
        return queryOne("SELECT * FROM payment_transactions WHERE idempotency_key = ?", PAYMENT_MAPPER, key);
    }

    public long insertPayment(long orderId, String providerCode, String providerTransactionId,
                              String idempotencyKey, long amountMinor, String currencyCode) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO payment_transactions
                        (order_id, provider_code, provider_transaction_id, idempotency_key, amount_minor, currency_code)
                    VALUES (?, ?, ?, ?, ?, ?)
                    """, Statement.RETURN_GENERATED_KEYS);
            statement.setLong(1, orderId);
            statement.setString(2, providerCode);
            statement.setString(3, providerTransactionId);
            statement.setString(4, idempotencyKey);
            statement.setLong(5, amountMinor);
            statement.setString(6, currencyCode);
            return statement;
        }, keyHolder);
        Number key = keyHolder.getKey();
        return key.longValue();
    }

    public int transitionPayment(long id, String expectedStatus, String newStatus, String failureCode) {
        return jdbc.update("""
                UPDATE payment_transactions
                SET transaction_status = ?, failure_code = ?
                WHERE id = ? AND transaction_status = ?
                """, newStatus, failureCode, id, expectedStatus);
    }

    public boolean webhookExists(String providerCode, String eventId) {
        Integer count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM provider_webhook_events
                WHERE provider_code = ? AND provider_event_id = ?
                """, Integer.class, providerCode, eventId);
        return count != null && count > 0;
    }

    public void insertWebhook(String providerCode, String eventId, String eventType) {
        jdbc.update("""
                INSERT INTO provider_webhook_events (provider_code, provider_event_id, event_type, processing_status)
                VALUES (?, ?, ?, 'RECEIVED')
                """, providerCode, eventId, eventType);
    }

    public void markWebhook(String providerCode, String eventId, String status) {
        jdbc.update("""
                UPDATE provider_webhook_events
                SET processing_status = ?, processed_at = CURRENT_TIMESTAMP(6)
                WHERE provider_code = ? AND provider_event_id = ?
                """, status, providerCode, eventId);
    }

    public Optional<PaymentTransaction> findPaymentByProviderReference(String providerCode, String reference) {
        return queryOne("""
                SELECT * FROM payment_transactions
                WHERE provider_code = ? AND provider_transaction_id = ?
                """, PAYMENT_MAPPER, providerCode, reference);
    }

    public long sumRefundsForUpdate(long paymentId) {
        Long amount = jdbc.queryForObject("""
                SELECT COALESCE(SUM(amount_minor), 0) FROM refunds
                WHERE payment_transaction_id = ? AND refund_status IN ('PENDING', 'SUCCEEDED')
                """, Long.class, paymentId);
        return amount == null ? 0 : amount;
    }

    public Optional<RefundRequest> findRefundByIdempotencyKey(String key) {
        return queryOne("SELECT * FROM refunds WHERE idempotency_key = ?", REFUND_MAPPER, key);
    }

    public long insertRefund(long paymentId, String key, long amountMinor, String reason) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO refunds (payment_transaction_id, idempotency_key, amount_minor, reason)
                    VALUES (?, ?, ?, ?)
                    """, Statement.RETURN_GENERATED_KEYS);
            statement.setLong(1, paymentId);
            statement.setString(2, key);
            statement.setLong(3, amountMinor);
            statement.setString(4, reason);
            return statement;
        }, keyHolder);
        return keyHolder.getKey().longValue();
    }

    public Optional<RefundRequest> findRefund(long id) {
        return queryOne("SELECT * FROM refunds WHERE id = ?", REFUND_MAPPER, id);
    }

    private <T> Optional<T> queryOne(String sql, RowMapper<T> mapper, Object... args) {
        List<T> rows = jdbc.query(sql, mapper, args);
        return rows.stream().findFirst();
    }
}
