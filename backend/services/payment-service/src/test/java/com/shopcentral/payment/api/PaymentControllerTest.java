package com.shopcentral.payment.api;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;

import com.shopcentral.payment.domain.PaymentTransaction;
import com.shopcentral.payment.service.PaymentService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.context.annotation.Import;
import com.shopcentral.payment.config.SecurityConfig;

@WebMvcTest(
        controllers = PaymentController.class,
        properties = {
                "shopcentral.security.jwt-secret=unit-test-secret-with-at-least-thirty-two-bytes",
                "spring.jackson.deserialization.fail-on-unknown-properties=true"
        })
@Import(SecurityConfig.class)
class PaymentControllerTest {
    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PaymentService paymentService;

    @Test
    void customerCanReadOwnPaymentThroughOwnershipPolicy() throws Exception {
        when(paymentService.getPayment(eq(7L), any())).thenReturn(payment());

        mockMvc.perform(get("/api/v1/payments/7").with(jwt()
                        .jwt(token -> token.subject("42"))
                        .authorities(authorities("ROLE_USER", "orders.read.own"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andExpect(jsonPath("$.data.providerReference").value("••••234567"))
                .andExpect(jsonPath("$.data.idempotencyKey").doesNotExist());

        verify(paymentService).getPayment(eq(7L), any());
    }

    @Test
    void missingReadPermissionIsDeniedAtTheApiBoundary() throws Exception {
        mockMvc.perform(get("/api/v1/payments/7").with(jwt()
                        .jwt(token -> token.subject("42"))
                        .authorities(authorities("ROLE_USER"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    @Test
    void financeRoleWithoutRefundPermissionCannotRequestARefund() throws Exception {
        mockMvc.perform(post("/api/v1/payments/7/refunds")
                        .with(jwt().jwt(token -> token.subject("9"))
                                .authorities(authorities("ROLE_FINANCE")))
                        .header("Idempotency-Key", "refund-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amountMinor\":100,\"reason\":\"test\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    @Test
    void paymentInputCannotAssertAmountOrPaidStatus() throws Exception {
        mockMvc.perform(post("/api/v1/payments")
                        .with(jwt().jwt(token -> token.subject("42"))
                                .authorities(authorities("ROLE_USER", "orders.read.own")))
                        .header("Idempotency-Key", "order-payment-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orderId":12,"amountMinor":1,"status":"CAPTURED"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"));
    }

    @Test
    void anonymousWebhookWithoutValidMockSignatureIsRejected() throws Exception {
        when(paymentService.acceptMockWebhook(any(), any())).thenThrow(
                new com.shopcentral.payment.domain.PaymentException(
                        org.springframework.http.HttpStatus.UNAUTHORIZED,
                        "INVALID_WEBHOOK_SIGNATURE", "Mock webhook signature is invalid"));

        mockMvc.perform(post("/api/v1/webhooks/mock")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Mock-Signature", "sha256=" + "0".repeat(64))
                        .content("{}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("INVALID_WEBHOOK_SIGNATURE"));
    }

    private static PaymentTransaction payment() {
        Instant now = Instant.parse("2026-01-01T00:00:00Z");
        return new PaymentTransaction(7, 12, "MOCK", "mock_12345678901234567_234567",
                "secret-idempotency-key", 2599, "USD", "PENDING", null, now, now);
    }

    private static List<GrantedAuthority> authorities(String... values) {
        return java.util.Arrays.stream(values)
                .map(value -> (GrantedAuthority) new SimpleGrantedAuthority(value)).toList();
    }
}
