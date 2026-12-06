package com.shopcentral.order.store;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.shopcentral.order.api.ApiException;
import com.shopcentral.order.model.AddressSnapshot;
import com.shopcentral.order.model.CheckoutCommand;
import com.shopcentral.order.model.CheckoutRecord;
import com.shopcentral.order.model.OrderDetail;
import com.shopcentral.order.model.OrderItemSnapshot;
import com.shopcentral.order.model.OrderPage;
import com.shopcentral.order.model.OrderSearch;
import com.shopcentral.order.model.OrderStatus;
import com.shopcentral.order.model.OrderSummary;
import com.shopcentral.order.model.StatusHistoryEntry;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Repository
public class JdbcOrderStore implements OrderStore {
    private static final String SUMMARY_COLUMNS = """
            id, order_number, user_id, order_status, currency_code, subtotal_minor,
            discount_minor, tax_minor, shipping_minor, total_minor, placed_at
            """;

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;

    public JdbcOrderStore(JdbcTemplate jdbc, PlatformTransactionManager transactionManager) {
        this.jdbc = jdbc;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    @Override
    public Optional<CheckoutRecord> findCheckout(long userId, String idempotencyKey) {
        return jdbc.query("""
                SELECT request_hash, order_id, expires_at
                FROM checkout_idempotency WHERE user_id = ? AND idempotency_key = ?
                """, resultSet -> {
            if (!resultSet.next()) {
                return Optional.empty();
            }
            Timestamp expiresAt = resultSet.getTimestamp("expires_at");
            long orderId = resultSet.getLong("order_id");
            Long nullableOrderId = resultSet.wasNull() ? null : orderId;
            return Optional.of(new CheckoutRecord(resultSet.getBytes("request_hash"), nullableOrderId,
                    expiresAt.toInstant()));
        }, userId, idempotencyKey);
    }

    @Override
    public long createOrder(CheckoutCommand command) {
        try {
            return transactions.execute(status -> createOrderTransaction(command));
        } catch (DuplicateKeyException exception) {
            throw exception;
        }
    }

    private long createOrderTransaction(CheckoutCommand command) {
        Timestamp now = Timestamp.from(Instant.now());
        jdbc.update("DELETE FROM checkout_idempotency WHERE user_id = ? AND idempotency_key = ? AND expires_at <= ?",
                command.userId(), command.idempotencyKey(), now);
        jdbc.update("""
                INSERT INTO checkout_idempotency
                    (user_id, idempotency_key, request_hash, order_id, expires_at)
                VALUES (?, ?, ?, NULL, ?)
                """, command.userId(), command.idempotencyKey(), command.requestHash(),
                Timestamp.from(command.expiresAt()));

        KeyHolder orderKey = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO orders
                        (order_number, user_id, order_status, currency_code, subtotal_minor,
                         discount_minor, tax_minor, shipping_minor, total_minor)
                    VALUES (?, ?, 'PENDING', ?, ?, 0, 0, 0, ?)
                    """, Statement.RETURN_GENERATED_KEYS);
            statement.setString(1, command.orderNumber());
            statement.setLong(2, command.userId());
            statement.setString(3, command.currencyCode());
            statement.setLong(4, command.subtotalMinor());
            statement.setLong(5, command.subtotalMinor());
            return statement;
        }, orderKey);
        Number generatedId = orderKey.getKey();
        if (generatedId == null) {
            throw new IllegalStateException("MySQL did not return the generated order ID");
        }
        long orderId = generatedId.longValue();

        AddressSnapshot address = command.shippingAddress();
        jdbc.update("""
                INSERT INTO order_addresses
                    (order_id, address_type, recipient_name, phone_e164, address_line_1, address_line_2,
                     locality, administrative_area, postal_code, country_code)
                VALUES (?, 'SHIPPING', ?, ?, ?, ?, ?, ?, ?, ?)
                """, orderId, address.recipientName(), address.phoneE164(), address.addressLine1(),
                address.addressLine2(), address.locality(), address.administrativeArea(), address.postalCode(),
                address.countryCode());

        for (OrderItemSnapshot item : command.items()) {
            jdbc.update("""
                    INSERT INTO order_items
                        (order_id, product_id, product_variant_id, product_name_snapshot, sku_snapshot,
                         quantity, unit_price_minor, discount_minor, tax_minor, line_total_minor)
                    VALUES (?, ?, ?, ?, ?, ?, ?, 0, 0, ?)
                    """, orderId, item.productId(), item.productVariantId(), item.productName(), item.sku(),
                    item.quantity(), item.unitPriceMinor(), item.lineTotalMinor());
        }
        jdbc.update("""
                INSERT INTO order_status_history
                    (order_id, from_status, to_status, changed_by_user_id, reason)
                VALUES (?, NULL, 'PENDING', ?, 'Order placed')
                """, orderId, command.userId());
        jdbc.update("UPDATE checkout_idempotency SET order_id = ? WHERE user_id = ? AND idempotency_key = ?",
                orderId, command.userId(), command.idempotencyKey());
        return orderId;
    }

    @Override
    public OrderPage<OrderSummary> findOwnedOrders(long userId, int page, int size) {
        long offset = (long) page * size;
        List<OrderSummary> items = jdbc.query("SELECT " + SUMMARY_COLUMNS
                        + " FROM orders WHERE user_id = ? ORDER BY placed_at DESC, id DESC LIMIT ? OFFSET ?",
                summaryMapper(), userId, size, offset);
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM orders WHERE user_id = ?", Long.class, userId);
        return new OrderPage<>(items, page, size, total == null ? 0 : total);
    }

    @Override
    public Optional<OrderDetail> findOwnedOrder(long userId, long orderId) {
        return findSummary("SELECT " + SUMMARY_COLUMNS + " FROM orders WHERE id = ? AND user_id = ?",
                orderId, userId).map(this::detail);
    }

    @Override
    public OrderPage<OrderSummary> searchOrders(OrderSearch search) {
        StringBuilder where = new StringBuilder(" WHERE 1 = 1");
        List<Object> arguments = new ArrayList<>();
        if (search.status() != null) {
            where.append(" AND order_status = ?");
            arguments.add(search.status().name());
        }
        if (search.userId() != null) {
            where.append(" AND user_id = ?");
            arguments.add(search.userId());
        }
        if (search.orderNumber() != null && !search.orderNumber().isBlank()) {
            where.append(" AND order_number LIKE ?");
            arguments.add("%" + search.orderNumber().trim() + "%");
        }
        List<OrderSummary> items = new ArrayList<>(jdbc.query("SELECT " + SUMMARY_COLUMNS + " FROM orders"
                + where + " ORDER BY placed_at DESC, id DESC LIMIT ? OFFSET ?",
                summaryMapper(), appendPageArguments(arguments, search.size(), (long) search.page() * search.size())));
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM orders" + where, Long.class, arguments.toArray());
        return new OrderPage<>(items, search.page(), search.size(), total == null ? 0 : total);
    }

    @Override
    public Optional<OrderDetail> findOrder(long orderId) {
        return findSummary("SELECT " + SUMMARY_COLUMNS + " FROM orders WHERE id = ?", orderId)
                .map(this::detail);
    }

    @Override
    public void transition(long orderId, Long ownerId, long actorUserId, OrderStatus target, String reason) {
        transactions.executeWithoutResult(transactionStatus -> {
            List<LockedOrder> rows;
            if (ownerId == null) {
                rows = jdbc.query("""
                        SELECT user_id, order_status FROM orders WHERE id = ? FOR UPDATE
                        """, (rs, row) -> new LockedOrder(rs.getLong("user_id"),
                        OrderStatus.valueOf(rs.getString("order_status"))), orderId);
            } else {
                rows = jdbc.query("""
                        SELECT user_id, order_status FROM orders
                        WHERE id = ? AND user_id = ? FOR UPDATE
                        """, (rs, row) -> new LockedOrder(rs.getLong("user_id"),
                        OrderStatus.valueOf(rs.getString("order_status"))), orderId, ownerId);
            }
            if (rows.isEmpty()) {
                throw ApiException.notFound("Order was not found");
            }
            OrderStatus from = rows.get(0).status();
            if (!from.mayTransitionTo(target)) {
                throw ApiException.conflict("Order cannot transition from " + from + " to " + target);
            }
            jdbc.update("""
                    UPDATE orders SET order_status = ?,
                        cancelled_at = CASE WHEN ? = 'CANCELLED' THEN CURRENT_TIMESTAMP(6) ELSE cancelled_at END
                    WHERE id = ?
                    """, target.name(), target.name(), orderId);
            jdbc.update("""
                    INSERT INTO order_status_history
                        (order_id, from_status, to_status, changed_by_user_id, reason)
                    VALUES (?, ?, ?, ?, ?)
                    """, orderId, from.name(), target.name(), actorUserId, reason);
        });
    }

    private Optional<OrderSummary> findSummary(String sql, Object... args) {
        List<OrderSummary> result = jdbc.query(sql, summaryMapper(), args);
        return result.stream().findFirst();
    }

    private OrderDetail detail(OrderSummary summary) {
        List<AddressSnapshot> addresses = jdbc.query("""
                SELECT recipient_name, phone_e164, address_line_1, address_line_2, locality,
                       administrative_area, postal_code, country_code
                FROM order_addresses WHERE order_id = ? AND address_type = 'SHIPPING'
                """, (rs, row) -> new AddressSnapshot(
                rs.getString("recipient_name"), rs.getString("phone_e164"), rs.getString("address_line_1"),
                rs.getString("address_line_2"), rs.getString("locality"), rs.getString("administrative_area"),
                rs.getString("postal_code"), rs.getString("country_code")), summary.id());
        List<OrderItemSnapshot> items = jdbc.query("""
                SELECT product_id, product_variant_id, product_name_snapshot, sku_snapshot, quantity,
                       unit_price_minor, discount_minor, tax_minor, line_total_minor
                FROM order_items WHERE order_id = ? ORDER BY id
                """, (rs, row) -> new OrderItemSnapshot(
                rs.getLong("product_id"), rs.getLong("product_variant_id"), rs.getString("product_name_snapshot"),
                rs.getString("sku_snapshot"), rs.getInt("quantity"), rs.getLong("unit_price_minor"),
                rs.getLong("discount_minor"), rs.getLong("tax_minor"), rs.getLong("line_total_minor")), summary.id());
        List<StatusHistoryEntry> history = jdbc.query("""
                SELECT from_status, to_status, changed_by_user_id, reason, changed_at
                FROM order_status_history WHERE order_id = ? ORDER BY changed_at, id
                """, (rs, row) -> {
            String from = rs.getString("from_status");
            long changedBy = rs.getLong("changed_by_user_id");
            Long nullableChangedBy = rs.wasNull() ? null : changedBy;
            return new StatusHistoryEntry(from == null ? null : OrderStatus.valueOf(from),
                    OrderStatus.valueOf(rs.getString("to_status")), nullableChangedBy,
                    rs.getString("reason"), rs.getTimestamp("changed_at").toInstant());
        }, summary.id());
        return new OrderDetail(summary, addresses.stream().findFirst().orElse(null), items, history);
    }

    private static RowMapper<OrderSummary> summaryMapper() {
        return (rs, row) -> new OrderSummary(
                rs.getLong("id"), rs.getString("order_number"), rs.getLong("user_id"),
                OrderStatus.valueOf(rs.getString("order_status")), rs.getString("currency_code"),
                rs.getLong("subtotal_minor"), rs.getLong("discount_minor"), rs.getLong("tax_minor"),
                rs.getLong("shipping_minor"), rs.getLong("total_minor"),
                rs.getTimestamp("placed_at").toInstant());
    }

    private static Object[] appendPageArguments(List<Object> arguments, int size, long offset) {
        List<Object> result = new ArrayList<>(arguments);
        result.add(size);
        result.add(offset);
        return result.toArray();
    }

    private record LockedOrder(long userId, OrderStatus status) {
    }
}
