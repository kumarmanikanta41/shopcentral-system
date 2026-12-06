package com.shopcentral.cart.api;

import java.util.List;

public record CartView(long cartId, String currencyCode, List<CartItemView> items) {
    public record CartItemView(long itemId, long variantId, int quantity) {
    }
}
