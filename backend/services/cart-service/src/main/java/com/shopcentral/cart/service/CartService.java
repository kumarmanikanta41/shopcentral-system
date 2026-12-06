package com.shopcentral.cart.service;

import com.shopcentral.cart.api.ApiException;
import com.shopcentral.cart.api.CartView;
import com.shopcentral.cart.domain.CartItemRecord;
import com.shopcentral.cart.domain.CartRecord;
import com.shopcentral.cart.repository.CartRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class CartService {
    private static final int MAX_QUANTITY = 99;

    private final CartRepository cartRepository;
    private final String currencyCode;

    public CartService(
            CartRepository cartRepository,
            @Value("${shopcentral.cart.currency-code}") String currencyCode
    ) {
        if (!currencyCode.matches("[A-Z]{3}")) {
            throw new IllegalStateException("CART_CURRENCY_CODE must be a three-letter uppercase code");
        }
        this.cartRepository = cartRepository;
        this.currencyCode = currencyCode;
    }

    @Transactional
    public CartView getCart(long ownerId) {
        CartRecord cart = activeCart(ownerId);
        return view(cart);
    }

    @Transactional
    public CartView putItem(long ownerId, long variantId, int quantity) {
        requireValidQuantity(variantId, quantity);
        CartRecord cart = activeCart(ownerId);
        cartRepository.putItem(cart.id(), variantId, quantity);
        return view(cart);
    }

    @Transactional
    public CartView removeItem(long ownerId, long variantId) {
        if (variantId <= 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED",
                    "variantId must be positive");
        }
        CartRecord cart = activeCart(ownerId);
        cartRepository.removeItem(cart.id(), variantId);
        return view(cart);
    }

    private CartRecord activeCart(long ownerId) {
        CartRecord cart = cartRepository.findOrCreateCart(ownerId, currencyCode);
        if (!"ACTIVE".equals(cart.status())) {
            throw new ApiException(HttpStatus.CONFLICT, "CART_NOT_ACTIVE",
                    "The owner's cart is not active");
        }
        return cart;
    }

    private CartView view(CartRecord cart) {
        List<CartView.CartItemView> items = cartRepository.findItems(cart.id()).stream()
                .map(this::itemView)
                .toList();
        return new CartView(cart.id(), cart.currencyCode(), items);
    }

    private CartView.CartItemView itemView(CartItemRecord item) {
        return new CartView.CartItemView(item.id(), item.variantId(), item.quantity());
    }

    private void requireValidQuantity(long variantId, int quantity) {
        if (variantId <= 0 || quantity <= 0 || quantity > MAX_QUANTITY) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED",
                    "variantId must be positive and quantity must be between 1 and " + MAX_QUANTITY);
        }
    }
}
