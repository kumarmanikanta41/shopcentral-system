package com.shopcentral.payment.api;

import com.shopcentral.payment.service.PaymentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class PaymentController {
    private final PaymentService payments;

    public PaymentController(PaymentService payments) {
        this.payments = payments;
    }

    @Operation(summary = "Initiate mock payment for an order", security = @SecurityRequirement(name = "bearer-jwt"))
    @PreAuthorize("hasAuthority('ROLE_USER') and hasAuthority('orders.read.own')")
    @PostMapping("/payments")
    public ResponseEntity<ApiEnvelope<PaymentResponse.Payment>> initiate(
            @Valid @RequestBody PaymentRequests.Initiate request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestHeader(value = "X-Request-Id", required = false) String requestId,
            Authentication authentication) {
        PaymentResponse.Payment payment = PaymentResponse.Payment.from(
                payments.initiate(request, idempotencyKey, authentication));
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiEnvelope.success(payment, requestId));
    }

    @Operation(summary = "Read a payment status", security = @SecurityRequirement(name = "bearer-jwt"))
    @PreAuthorize("hasAuthority('payments.read') or (hasAuthority('ROLE_USER') and hasAuthority('orders.read.own'))")
    @GetMapping("/payments/{paymentId}")
    public ApiEnvelope<PaymentResponse.Payment> getPayment(
            @PathVariable long paymentId,
            @RequestHeader(value = "X-Request-Id", required = false) String requestId,
            Authentication authentication) {
        return ApiEnvelope.success(PaymentResponse.Payment.from(payments.getPayment(paymentId, authentication)), requestId);
    }

    @Operation(summary = "Request a refund", security = @SecurityRequirement(name = "bearer-jwt"))
    @PreAuthorize("hasAuthority('ROLE_FINANCE') and hasAuthority('refunds.request')")
    @PostMapping("/payments/{paymentId}/refunds")
    public ResponseEntity<ApiEnvelope<PaymentResponse.Refund>> requestRefund(
            @PathVariable long paymentId,
            @Valid @RequestBody PaymentRequests.Refund request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestHeader(value = "X-Request-Id", required = false) String requestId,
            Authentication authentication) {
        PaymentResponse.Refund refund = PaymentResponse.Refund.from(
                payments.requestRefund(paymentId, request, idempotencyKey, authentication));
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiEnvelope.success(refund, requestId));
    }

    @Operation(summary = "Receive a signed mock-provider event")
    @PostMapping("/webhooks/mock")
    public ResponseEntity<ApiEnvelope<PaymentService.WebhookResult>> mockWebhook(
            @RequestBody byte[] body,
            @RequestHeader(value = "X-Mock-Signature", required = false) String signature,
            @RequestHeader(value = "X-Request-Id", required = false) String requestId) {
        PaymentService.WebhookResult result = payments.acceptMockWebhook(body, signature);
        return ResponseEntity.accepted().body(ApiEnvelope.success(result, requestId));
    }
}
