package com.shopcentral.order.api;

import com.shopcentral.order.model.PaymentContext;
import com.shopcentral.order.config.InternalServiceTokenVerifier;
import com.shopcentral.order.service.OrderService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/api/v1/orders")
public class InternalOrderController {
    private static final String INTERNAL_TOKEN_HEADER = "X-Internal-Service-Token";

    private final OrderService orders;
    private final InternalServiceTokenVerifier tokenVerifier;

    public InternalOrderController(OrderService orders, InternalServiceTokenVerifier tokenVerifier) {
        this.orders = orders;
        this.tokenVerifier = tokenVerifier;
    }

    @GetMapping("/{orderId}/payment-context")
    public PaymentContext paymentContext(@AuthenticationPrincipal Jwt jwt, @PathVariable long orderId) {
        return orders.paymentContext(jwt.getSubject(), orderId);
    }

    @PostMapping("/{orderId}/payment-status")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void updatePaymentStatus(
            @RequestHeader(value = INTERNAL_TOKEN_HEADER, required = false) String token,
            @PathVariable long orderId,
            @RequestBody PaymentStatusRequest body) {
        tokenVerifier.requireValid(token);
        orders.updateFromPayment(orderId, body.status());
    }

    public record PaymentStatusRequest(String status) {
    }
}
