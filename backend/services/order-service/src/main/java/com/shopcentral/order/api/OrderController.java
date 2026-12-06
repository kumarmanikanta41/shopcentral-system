package com.shopcentral.order.api;

import com.shopcentral.order.model.CancelOrderRequest;
import com.shopcentral.order.model.CheckoutRequest;
import com.shopcentral.order.model.OrderDetail;
import com.shopcentral.order.model.OrderPage;
import com.shopcentral.order.model.OrderSummary;
import com.shopcentral.order.service.CheckoutResult;
import com.shopcentral.order.service.OrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/orders")
@Validated
@Tag(name = "Orders", description = "Customer-owned order history and checkout")
public class OrderController {
    private final OrderService orders;

    public OrderController(OrderService orders) {
        this.orders = orders;
    }

    @PostMapping
    @Operation(summary = "Create an order from the authenticated customer's cart")
    public ResponseEntity<ApiEnvelope<OrderDetail>> checkout(
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader("Idempotency-Key")
            @Pattern(regexp = "[A-Za-z0-9._:-]{1,128}") @Size(max = 128) String idempotencyKey,
            @Valid @RequestBody CheckoutRequest body,
            HttpServletRequest request) {
        CheckoutResult result = orders.checkout(jwt.getSubject(), jwt.getTokenValue(),
                idempotencyKey, body.shippingAddressId());
        return ResponseEntity.status(result.replayed() ? HttpStatus.OK : HttpStatus.CREATED)
                .body(ApiEnvelope.of(result.order(), requestId(request)));
    }

    @GetMapping
    @Operation(summary = "List the authenticated customer's orders")
    public ApiEnvelope<OrderPage<OrderSummary>> list(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            HttpServletRequest request) {
        return ApiEnvelope.of(orders.listOwned(jwt.getSubject(), page, size), requestId(request));
    }

    @GetMapping("/{orderId}")
    @Operation(summary = "Read an owned order and its immutable snapshots/history")
    public ApiEnvelope<OrderDetail> get(
            @AuthenticationPrincipal Jwt jwt, @PathVariable @Min(1) long orderId,
            HttpServletRequest request) {
        return ApiEnvelope.of(orders.getOwned(jwt.getSubject(), orderId), requestId(request));
    }

    @PostMapping("/{orderId}/cancel")
    @Operation(summary = "Cancel an owned order before shipment")
    public ApiEnvelope<OrderDetail> cancel(
            @AuthenticationPrincipal Jwt jwt, @PathVariable @Min(1) long orderId,
            @Valid @RequestBody(required = false) CancelOrderRequest body,
            HttpServletRequest request) {
        return ApiEnvelope.of(orders.cancelOwned(jwt.getSubject(), orderId,
                body == null ? null : body.reason()), requestId(request));
    }

    private static String requestId(HttpServletRequest request) {
        Object value = request.getAttribute(RequestIdFilter.ATTRIBUTE);
        return value == null ? "" : value.toString();
    }
}
