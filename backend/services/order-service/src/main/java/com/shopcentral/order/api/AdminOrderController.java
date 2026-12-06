package com.shopcentral.order.api;

import com.shopcentral.order.model.CancelOrderRequest;
import com.shopcentral.order.model.OrderDetail;
import com.shopcentral.order.model.OrderPage;
import com.shopcentral.order.model.OrderSearch;
import com.shopcentral.order.model.OrderStatus;
import com.shopcentral.order.model.OrderSummary;
import com.shopcentral.order.model.TransitionOrderRequest;
import com.shopcentral.order.service.OrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/orders")
@Validated
@Tag(name = "Admin Orders", description = "Permission-protected order operations")
public class AdminOrderController {
    private final OrderService orders;

    public AdminOrderController(OrderService orders) {
        this.orders = orders;
    }

    @GetMapping
    @Operation(summary = "Search all orders")
    public ApiEnvelope<OrderPage<OrderSummary>> search(
            @RequestParam(required = false) OrderStatus status,
            @RequestParam(required = false) @Min(1) Long userId,
            @RequestParam(required = false) @Size(max = 32) String orderNumber,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            HttpServletRequest request) {
        return ApiEnvelope.of(orders.search(new OrderSearch(status, userId, orderNumber, page, size)),
                requestId(request));
    }

    @GetMapping("/{orderId}")
    @Operation(summary = "Read any order and its snapshots/history")
    public ApiEnvelope<OrderDetail> get(
            @PathVariable @Min(1) long orderId, HttpServletRequest request) {
        return ApiEnvelope.of(orders.getForAdmin(orderId), requestId(request));
    }

    @PatchMapping("/{orderId}/status")
    @Operation(summary = "Apply a valid order lifecycle transition")
    public ApiEnvelope<OrderDetail> transition(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable @Min(1) long orderId,
            @Valid @RequestBody TransitionOrderRequest body,
            HttpServletRequest request) {
        return ApiEnvelope.of(orders.transition(jwt.getSubject(), orderId, body.status(), body.reason()),
                requestId(request));
    }

    @PostMapping("/{orderId}/cancel")
    @Operation(summary = "Cancel another customer's unshipped order")
    public ApiEnvelope<OrderDetail> cancel(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable @Min(1) long orderId,
            @Valid @RequestBody(required = false) CancelOrderRequest body,
            HttpServletRequest request) {
        return ApiEnvelope.of(orders.cancelForAdmin(jwt.getSubject(), orderId,
                body == null ? null : body.reason()), requestId(request));
    }

    private static String requestId(HttpServletRequest request) {
        Object value = request.getAttribute(RequestIdFilter.ATTRIBUTE);
        return value == null ? "" : value.toString();
    }
}
