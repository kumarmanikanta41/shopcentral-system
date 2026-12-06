package com.shopcentral.payment.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import com.shopcentral.payment.api.PaymentRequests;
import com.shopcentral.payment.domain.PaymentException;
import com.shopcentral.payment.domain.PaymentTransaction;
import com.shopcentral.payment.domain.RefundRequest;
import com.shopcentral.payment.integration.OrderServiceClient;
import com.shopcentral.payment.persistence.PaymentRepository;
import com.shopcentral.payment.provider.PaymentProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.dao.DuplicateKeyException;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {
    private static final String WEBHOOK_SECRET = "mock-webhook-secret-with-at-least-32-bytes";

    @Mock
    private PaymentRepository repository;
    @Mock
    private PaymentProvider provider;
    @Mock
    private OrderServiceClient orderService;

    private PaymentService paymentService;

    @BeforeEach
    void setUp() {
        paymentService = new PaymentService(repository, provider, orderService, WEBHOOK_SECRET);
    }

    @Test
    void paymentUsesAuthoritativeOrderAmountAndIsIdempotent() {
        var caller = caller("42", "ROLE_USER", "orders.read.own");
        when(orderService.paymentContext(12, caller))
                .thenReturn(new OrderServiceClient.PaymentContext(42, 2599, "USD", true));
        when(repository.findPaymentByIdempotencyKey("key-1")).thenReturn(java.util.Optional.empty());
        when(provider.code()).thenReturn("MOCK");
        when(provider.createTransactionReference()).thenReturn("mock-ref");
        when(repository.insertPayment(12, "MOCK", "mock-ref", "key-1", 2599, "USD")).thenReturn(7L);
        when(repository.findPayment(7)).thenReturn(java.util.Optional.of(payment("PENDING", 2599)));

        PaymentTransaction result = paymentService.initiate(new PaymentRequests.Initiate(12L), "key-1", caller);

        assertEquals(2599, result.amountMinor());
        assertEquals("PENDING", result.status());
        verify(repository).insertPayment(12, "MOCK", "mock-ref", "key-1", 2599, "USD");
    }

    @Test
    void idempotentPaymentRetryReturnsPriorResultAfterOrderBecomesNonPayable() {
        var caller = caller("42", "ROLE_USER", "orders.read.own");
        when(orderService.paymentContext(12, caller))
                .thenReturn(new OrderServiceClient.PaymentContext(42, 2599, "USD", false));
        PaymentTransaction existing = payment("CAPTURED", 2599);
        when(repository.findPaymentByIdempotencyKey("key-1")).thenReturn(java.util.Optional.of(existing));

        PaymentTransaction result = paymentService.initiate(new PaymentRequests.Initiate(12L), "key-1", caller);

        assertEquals("CAPTURED", result.status());
        verify(repository, never()).insertPayment(any(Long.class), any(), any(), any(), any(Long.class), any());
    }

    @Test
    void aDifferentKeyCannotCreateAnotherActivePaymentForTheSameOrder() {
        var caller = caller("42", "ROLE_USER", "orders.read.own");
        when(orderService.paymentContext(12, caller))
                .thenReturn(new OrderServiceClient.PaymentContext(42, 2599, "USD", true));
        when(repository.findPaymentByIdempotencyKey("key-2")).thenReturn(java.util.Optional.empty());
        when(provider.code()).thenReturn("MOCK");
        when(provider.createTransactionReference()).thenReturn("mock-ref-2");
        when(repository.insertPayment(12, "MOCK", "mock-ref-2", "key-2", 2599, "USD"))
                .thenThrow(new DuplicateKeyException("active order payment unique key"));

        PaymentException error = assertThrows(PaymentException.class, () -> paymentService.initiate(
                new PaymentRequests.Initiate(12L), "key-2", caller));

        assertEquals("PAYMENT_CONFLICT", error.code());
    }

    @Test
    void webhookRejectsInvalidSignatureBeforeParsingOrDatabaseAccess() {
        byte[] body = "{}".getBytes(StandardCharsets.UTF_8);
        PaymentException error = assertThrows(PaymentException.class,
                () -> paymentService.acceptMockWebhook(body, "sha256=" + "0".repeat(64)));

        assertEquals("INVALID_WEBHOOK_SIGNATURE", error.code());
        verify(repository, never()).insertWebhook(any(), any(), any());
    }

    @Test
    void capturedWebhookUpdatesOrderAfterPaymentTransition() throws Exception {
        byte[] body = """
                {"eventId":"capture-1","eventType":"payment.captured",
                 "providerTransactionId":"mock-ref","amountMinor":2599,"currencyCode":"USD"}
                """.getBytes(StandardCharsets.UTF_8);
        when(repository.webhookExists("MOCK", "capture-1")).thenReturn(false);
        when(repository.findPaymentByProviderReference("MOCK", "mock-ref"))
                .thenReturn(java.util.Optional.of(payment("PENDING", 2599)));
        when(repository.transitionPayment(4, "PENDING", "CAPTURED", null)).thenReturn(1);

        PaymentService.WebhookResult result = paymentService.acceptMockWebhook(body, sign(body));

        assertEquals("PROCESSED", result.status());
        verify(orderService).updatePaymentStatus(12, "CAPTURED");
        verify(repository).markWebhook("MOCK", "capture-1", "PROCESSED");
    }

    @Test
    void customerCannotReadAnotherUsersPayment() {
        var caller = caller("42", "ROLE_USER", "orders.read.own");
        when(repository.findPayment(4)).thenReturn(java.util.Optional.of(payment("CAPTURED", 1000)));
        when(orderService.paymentContext(12, caller))
                .thenReturn(new OrderServiceClient.PaymentContext(43, 1000, "USD", false));

        PaymentException error = assertThrows(PaymentException.class,
                () -> paymentService.getPayment(4, caller));

        assertEquals("PAYMENT_NOT_FOUND", error.code());
    }

    @Test
    void webhookRejectsUnknownAndDuplicateJsonProperties() throws Exception {
        byte[] body = """
                {"eventId":"e1","eventId":"e2","eventType":"payment.captured",
                 "providerTransactionId":"mock-1","amountMinor":2599,"currencyCode":"USD"}
                """.getBytes(StandardCharsets.UTF_8);
        PaymentException error = assertThrows(PaymentException.class,
                () -> paymentService.acceptMockWebhook(body, sign(body)));

        assertEquals("PAYMENT_INVALID", error.code());
        verify(repository, never()).webhookExists(any(), any());
    }

    @Test
    void financeRefundCannotExceedUnrefundedCapturedAmount() {
        var caller = caller("9", "ROLE_FINANCE", "refunds.request");
        when(repository.findRefundByIdempotencyKey("refund-1")).thenReturn(java.util.Optional.empty());
        when(repository.findPaymentForUpdate(4)).thenReturn(java.util.Optional.of(payment("CAPTURED", 1000)));
        when(repository.sumRefundsForUpdate(4)).thenReturn(900L);

        PaymentException error = assertThrows(PaymentException.class, () -> paymentService.requestRefund(
                4, new PaymentRequests.Refund(101L, "customer request"), "refund-1", caller));

        assertEquals("PAYMENT_INVALID", error.code());
        verify(repository, never()).insertRefund(eq(4L), any(), any(Long.class), any());
    }

    @Test
    void refundApprovalIsNotExposedBySchemaBackedService() {
        org.junit.jupiter.api.Assertions.assertFalse(java.util.Arrays.stream(PaymentService.class.getMethods())
                .anyMatch(method -> method.getName().toLowerCase().contains("approve")));
    }

    private static UsernamePasswordAuthenticationToken caller(String subject, String... authorities) {
        var grants = java.util.Arrays.stream(authorities).map(SimpleGrantedAuthority::new).toList();
        return new UsernamePasswordAuthenticationToken(subject, "unused", grants);
    }

    private static PaymentTransaction payment(String status, long amount) {
        Instant now = Instant.parse("2026-01-01T00:00:00Z");
        return new PaymentTransaction(4, 12, "MOCK", "mock-ref", "key", amount, "USD", status,
                null, now, now);
    }

    private static String sign(byte[] body) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(WEBHOOK_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return "sha256=" + HexFormat.of().formatHex(mac.doFinal(body));
    }
}
