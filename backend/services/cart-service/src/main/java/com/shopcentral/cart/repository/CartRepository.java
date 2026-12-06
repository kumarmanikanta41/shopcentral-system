package com.shopcentral.cart.repository;

import com.shopcentral.cart.domain.CartItemRecord;
import com.shopcentral.cart.domain.CartRecord;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public class CartRepository {
    private final JdbcTemplate jdbcTemplate;

    public CartRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public CartRecord findOrCreateCart(long userId, String currencyCode) {
        jdbcTemplate.update("""
                INSERT INTO carts (user_id, cart_status, currency_code)
                VALUES (?, 'ACTIVE', ?)
                ON DUPLICATE KEY UPDATE id = id
                """, userId, currencyCode);

        return jdbcTemplate.queryForObject("""
                SELECT id, cart_status, currency_code
                FROM carts
                WHERE user_id = ?
                """, (rs, rowNum) -> new CartRecord(
                rs.getLong("id"),
                rs.getString("cart_status"),
                rs.getString("currency_code")), userId);
    }

    public List<CartItemRecord> findItems(long cartId) {
        return jdbcTemplate.query("""
                SELECT id, product_variant_id, quantity
                FROM cart_items
                WHERE cart_id = ?
                ORDER BY id
                """, (rs, rowNum) -> new CartItemRecord(
                rs.getLong("id"),
                rs.getLong("product_variant_id"),
                rs.getInt("quantity")), cartId);
    }

    public void putItem(long cartId, long variantId, int quantity) {
        jdbcTemplate.update("""
                INSERT INTO cart_items (cart_id, product_variant_id, quantity)
                VALUES (?, ?, ?)
                ON DUPLICATE KEY UPDATE quantity = ?
                """, cartId, variantId, quantity, quantity);
    }

    public void removeItem(long cartId, long variantId) {
        jdbcTemplate.update("""
                DELETE FROM cart_items
                WHERE cart_id = ? AND product_variant_id = ?
                """, cartId, variantId);
    }
}
