package com.shopcentral.product.inventory;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import com.shopcentral.product.api.ApiException;
import com.shopcentral.product.inventory.InventoryModels.InventoryAdjustmentRequest;
import com.shopcentral.product.inventory.InventoryModels.InventoryView;
import com.shopcentral.product.inventory.InventoryModels.ReservationRequest;
import com.shopcentral.product.inventory.InventoryModels.ReservationView;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InventoryService {
    private static final long MAX_QUANTITY = Integer.MAX_VALUE;
    private final JdbcTemplate jdbc;

    public InventoryService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public InventoryView get(long variantId) {
        List<InventoryView> inventory = jdbc.query("SELECT variant_id, on_hand_quantity, reserved_quantity, "
                        + "low_stock_threshold, row_version FROM inventory WHERE variant_id = ?",
                (rs, row) -> view(rs.getLong("variant_id"), rs.getInt("on_hand_quantity"),
                        rs.getInt("reserved_quantity"), rs.getInt("low_stock_threshold"),
                        rs.getLong("row_version")), variantId);
        if (inventory.isEmpty()) {
            throw ApiException.notFound("Inventory not found");
        }
        return inventory.getFirst();
    }

    @Transactional
    public InventoryView adjust(long variantId, InventoryAdjustmentRequest request) {
        if (request.delta() == null || request.delta() == 0) {
            throw ApiException.invalid("delta must be a non-zero integer");
        }
        if (request.lowStockThreshold() != null && request.lowStockThreshold() < 0) {
            throw ApiException.invalid("lowStockThreshold must be non-negative");
        }
        InventoryView current = lockInventory(variantId);
        long updated = (long) current.onHandQuantity() + request.delta();
        if (updated < current.reservedQuantity() || updated < 0 || updated > MAX_QUANTITY) {
            throw ApiException.conflict("Adjustment would violate reserved stock or quantity bounds");
        }
        if (request.lowStockThreshold() != null) {
            jdbc.update("UPDATE inventory SET on_hand_quantity = ?, low_stock_threshold = ?, "
                            + "row_version = row_version + 1 WHERE variant_id = ?",
                    (int) updated, request.lowStockThreshold(), variantId);
        } else {
            jdbc.update("UPDATE inventory SET on_hand_quantity = ?, row_version = row_version + 1 "
                            + "WHERE variant_id = ?", (int) updated, variantId);
        }
        return get(variantId);
    }

    @Transactional
    public ReservationView reserve(ReservationRequest request) {
        Instant expiration = request.expiresAt() == null ? null : request.expiresAt().truncatedTo(ChronoUnit.MICROS);
        if (request.variantId() == null || request.variantId() < 1
                || request.orderId() == null || request.orderId() < 1
                || request.quantity() == null || request.quantity() < 1
                || expiration == null || !expiration.isAfter(Instant.now())) {
            throw ApiException.invalid("variantId, orderId, positive quantity, and future expiresAt are required");
        }
        List<ReservationView> prior = jdbc.query("SELECT id, variant_id, order_id, quantity, reservation_status, "
                        + "expires_at FROM inventory_reservations WHERE order_id = ? AND variant_id = ? FOR UPDATE",
                (rs, row) -> new ReservationView(rs.getLong("id"), rs.getLong("variant_id"),
                        rs.getLong("order_id"), rs.getInt("quantity"), rs.getString("reservation_status"),
                        rs.getTimestamp("expires_at").toInstant()), request.orderId(), request.variantId());
        if (!prior.isEmpty()) {
            ReservationView existing = prior.getFirst();
            if ("ACTIVE".equals(existing.status()) && existing.quantity() == request.quantity()
                    && existing.expiresAt().equals(expiration)) {
                return existing;
            }
            throw ApiException.conflict("A reservation already exists for this order and variant");
        }

        boolean purchasable = !jdbc.queryForList("SELECT v.id FROM product_variants v JOIN products p "
                        + "ON p.id = v.product_id WHERE v.id = ? AND v.is_active = TRUE "
                        + "AND p.product_status = 'ACTIVE' FOR UPDATE",
                Long.class, request.variantId()).isEmpty();
        if (!purchasable) {
            throw ApiException.conflict("Only active product variants can be reserved");
        }
        InventoryView inventory = lockInventory(request.variantId());
        if ((long) inventory.availableQuantity() < request.quantity()) {
            throw ApiException.conflict("Insufficient available inventory");
        }
        jdbc.update("UPDATE inventory SET reserved_quantity = reserved_quantity + ?, "
                + "row_version = row_version + 1 WHERE variant_id = ?", request.quantity(), request.variantId());
        jdbc.update("INSERT INTO inventory_reservations (variant_id, order_id, quantity, reservation_status, expires_at) "
                        + "VALUES (?, ?, ?, 'ACTIVE', ?)",
                        request.variantId(), request.orderId(), request.quantity(), Timestamp.from(expiration));
        Long reservationId = jdbc.queryForObject("SELECT id FROM inventory_reservations "
                + "WHERE order_id = ? AND variant_id = ?", Long.class, request.orderId(), request.variantId());
        return new ReservationView(reservationId, request.variantId(), request.orderId(), request.quantity(),
                "ACTIVE", expiration);
    }

    @Transactional
    public ReservationView release(long reservationId) {
        List<ReservationView> reservations = jdbc.query("SELECT id, variant_id, order_id, quantity, "
                        + "reservation_status, expires_at FROM inventory_reservations WHERE id = ? FOR UPDATE",
                (rs, row) -> new ReservationView(rs.getLong("id"), rs.getLong("variant_id"),
                        rs.getLong("order_id"), rs.getInt("quantity"), rs.getString("reservation_status"),
                        rs.getTimestamp("expires_at").toInstant()), reservationId);
        if (reservations.isEmpty()) {
            throw ApiException.notFound("Reservation not found");
        }
        ReservationView reservation = reservations.getFirst();
        if ("RELEASED".equals(reservation.status()) || "EXPIRED".equals(reservation.status())) {
            return reservation;
        }
        if (!"ACTIVE".equals(reservation.status())) {
            throw ApiException.conflict("Only active reservations can be released");
        }
        lockInventory(reservation.variantId());
        int released = jdbc.update("UPDATE inventory SET reserved_quantity = reserved_quantity - ?, "
                        + "row_version = row_version + 1 WHERE variant_id = ? AND reserved_quantity >= ?",
                reservation.quantity(), reservation.variantId(), reservation.quantity());
        if (released != 1) {
            throw ApiException.conflict("Reservation stock is inconsistent");
        }
        jdbc.update("UPDATE inventory_reservations SET reservation_status = 'RELEASED', "
                + "released_at = CURRENT_TIMESTAMP(6) WHERE id = ?", reservationId);
        return new ReservationView(reservation.reservationId(), reservation.variantId(), reservation.orderId(),
                reservation.quantity(), "RELEASED", reservation.expiresAt());
    }

    @Transactional
    public List<ReservationView> commitOrder(long orderId) {
        List<ReservationView> reservations = reservationsForOrder(orderId);
        if (reservations.isEmpty()) {
            throw ApiException.notFound("Order inventory reservations were not found");
        }
        if (reservations.stream().allMatch(reservation -> "COMMITTED".equals(reservation.status()))) {
            return reservations;
        }
        if (reservations.stream().anyMatch(reservation ->
                !"ACTIVE".equals(reservation.status()) || !reservation.expiresAt().isAfter(Instant.now()))) {
            throw ApiException.conflict("All order inventory reservations must be active and unexpired");
        }
        for (ReservationView reservation : reservations) {
            lockInventory(reservation.variantId());
        }
        for (ReservationView reservation : reservations) {
            int updated = jdbc.update("""
                    UPDATE inventory
                    SET on_hand_quantity = on_hand_quantity - ?,
                        reserved_quantity = reserved_quantity - ?,
                        row_version = row_version + 1
                    WHERE variant_id = ? AND on_hand_quantity >= ? AND reserved_quantity >= ?
                    """, reservation.quantity(), reservation.quantity(), reservation.variantId(),
                    reservation.quantity(), reservation.quantity());
            if (updated != 1) {
                throw ApiException.conflict("Reserved inventory is inconsistent");
            }
            jdbc.update("""
                    UPDATE inventory_reservations
                    SET reservation_status = 'COMMITTED'
                    WHERE id = ? AND reservation_status = 'ACTIVE'
                    """, reservation.reservationId());
        }
        return reservationsForOrder(orderId);
    }

    @Transactional
    public List<ReservationView> releaseOrder(long orderId) {
        List<ReservationView> reservations = reservationsForOrder(orderId);
        if (reservations.isEmpty()) {
            return List.of();
        }
        for (ReservationView reservation : reservations) {
            if ("COMMITTED".equals(reservation.status())) {
                throw ApiException.conflict("Committed order inventory cannot be released");
            }
            if ("ACTIVE".equals(reservation.status())) {
                lockInventory(reservation.variantId());
            }
        }
        for (ReservationView reservation : reservations) {
            if (!"ACTIVE".equals(reservation.status())) {
                continue;
            }
            int updated = jdbc.update("""
                    UPDATE inventory
                    SET reserved_quantity = reserved_quantity - ?, row_version = row_version + 1
                    WHERE variant_id = ? AND reserved_quantity >= ?
                    """, reservation.quantity(), reservation.variantId(), reservation.quantity());
            if (updated != 1) {
                throw ApiException.conflict("Reserved inventory is inconsistent");
            }
            jdbc.update("""
                    UPDATE inventory_reservations
                    SET reservation_status = 'RELEASED', released_at = CURRENT_TIMESTAMP(6)
                    WHERE id = ? AND reservation_status = 'ACTIVE'
                    """, reservation.reservationId());
        }
        return reservationsForOrder(orderId);
    }

    private List<ReservationView> reservationsForOrder(long orderId) {
        if (orderId <= 0) {
            throw ApiException.invalid("orderId must be positive");
        }
        return jdbc.query("""
                SELECT id, variant_id, order_id, quantity, reservation_status, expires_at
                FROM inventory_reservations
                WHERE order_id = ?
                ORDER BY variant_id
                FOR UPDATE
                """, (rs, row) -> new ReservationView(rs.getLong("id"), rs.getLong("variant_id"),
                rs.getLong("order_id"), rs.getInt("quantity"), rs.getString("reservation_status"),
                rs.getTimestamp("expires_at").toInstant()), orderId);
    }

    private InventoryView lockInventory(long variantId) {
        List<InventoryView> rows = jdbc.query("SELECT variant_id, on_hand_quantity, reserved_quantity, "
                        + "low_stock_threshold, row_version FROM inventory WHERE variant_id = ? FOR UPDATE",
                (rs, row) -> view(rs.getLong("variant_id"), rs.getInt("on_hand_quantity"),
                        rs.getInt("reserved_quantity"), rs.getInt("low_stock_threshold"),
                        rs.getLong("row_version")), variantId);
        if (rows.isEmpty()) {
            throw ApiException.notFound("Inventory not found");
        }
        return rows.getFirst();
    }

    private static InventoryView view(long variantId, int onHand, int reserved, int threshold, long rowVersion) {
        return new InventoryView(variantId, onHand, reserved, onHand - reserved, threshold, rowVersion);
    }
}
