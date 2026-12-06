package com.shopcentral.cart.api;

import com.shopcentral.cart.service.CartService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Validated
@RequestMapping("/api/v1/cart")
@SecurityRequirement(name = "bearerAuth")
public class CartController {
    private final CartService cartService;

    public CartController(CartService cartService) {
        this.cartService = cartService;
    }

    @GetMapping
    @Operation(summary = "Get the authenticated owner's cart")
    public ResponseEntity<ApiResponse<CartView>> getCart(
            @AuthenticationPrincipal Jwt jwt,
            HttpServletRequest request
    ) {
        CartView cart = cartService.getCart(AuthenticatedOwner.from(jwt));
        return ResponseEntity.ok(ApiResponse.success(cart, requestId(request)));
    }

    @PostMapping("/items")
    @Operation(summary = "Add or replace a cart item quantity")
    public ResponseEntity<ApiResponse<CartView>> addItem(
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CartItemRequest body,
            HttpServletRequest request
    ) {
        CartView cart = cartService.putItem(AuthenticatedOwner.from(jwt), body.variantId(), body.quantity());
        return ResponseEntity.ok(ApiResponse.success(cart, requestId(request)));
    }

    @PutMapping("/items/{variantId}")
    @Operation(summary = "Set a cart item quantity")
    public ResponseEntity<ApiResponse<CartView>> updateItem(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable @Positive long variantId,
            @Valid @RequestBody CartQuantityRequest body,
            HttpServletRequest request
    ) {
        CartView cart = cartService.putItem(AuthenticatedOwner.from(jwt), variantId, body.quantity());
        return ResponseEntity.ok(ApiResponse.success(cart, requestId(request)));
    }

    @DeleteMapping("/items/{variantId}")
    @Operation(summary = "Remove a cart item")
    public ResponseEntity<ApiResponse<CartView>> removeItem(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable @Positive long variantId,
            HttpServletRequest request
    ) {
        CartView cart = cartService.removeItem(AuthenticatedOwner.from(jwt), variantId);
        return ResponseEntity.ok(ApiResponse.success(cart, requestId(request)));
    }

    private String requestId(HttpServletRequest request) {
        Object value = request.getAttribute(RequestIdFilter.REQUEST_ID_ATTRIBUTE);
        return value instanceof String id ? id : "unknown";
    }
}
