package com.shopcentral.payment.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;

import java.io.IOException;
import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopcentral.payment.api.PaymentRequests;
import com.shopcentral.payment.domain.PaymentException;
import com.shopcentral.payment.domain.PaymentTransaction;
import com.shopcentral.payment.domain.RefundRequest;
import com.shopcentral.payment.integration.OrderServiceClient;
import com.shopcentral.payment.persistence.PaymentRepository;
import com.shopcentral.payment.provider.PaymentProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

@Service
public class PaymentService {
    private static final Set<String> WEBHOOK_EVENT_TYPES = Set.of(
            "payment.authorized", "payment.captured", "payment.failed", "payment.cancelled");
    private static final Map<String, String> TARGET_STATES = Map.of(
            "payment.authorized", "AUTHORIZED",
            "payment.captured", "CAPTURED",
            "payment.failed", "FAILED",
            "payment.cancelled", "CANCELLED");
    private static final Logger LOGGER = LoggerFactory.getLogger(PaymentService.class);
    private static final ObjectMapper WEBHOOK_MAPPER = new ObjectMapper(
            JsonFactory.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build())
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, true);

    private final PaymentRepository repository;
    private final PaymentProvider provider;
    private final OrderServiceClient orderService;
    private final String webhookSecret;

    public PaymentService(
            PaymentRepository repository,
            PaymentProvider provider,
            OrderServiceClient orderService,
            @Value("${shopcentral.payment.mock-webhook-secret:}") String webhookSecret) {
        this.repository = repository;
        this.provider = provider;
        this.orderService = orderService;
        this.webhookSecret = webhookSecret;
    }

    @Transactional
    public PaymentTransaction initiate(PaymentRequests.Initiate request, String idempotencyKey, Authentication caller) {
        String key = requireIdempotencyKey(idempotencyKey);
        requireAuthority(caller, "ROLE_USER");
        requireAuthority(caller, "orders.read.own");

        var context = orderService.paymentContext(request.orderId(), caller);
        long subjectId = subjectId(caller);
        if (context.ownerId() != subjectId) {
            throw PaymentException.notFound();
        }

        var existing = repository.findPaymentByIdempotencyKey(key);
        if (existing.isPresent()) {
            PaymentTransaction payment = existing.get();
            if (payment.orderId() != request.orderId() || payment.amountMinor() != context.amountMinor()
                    || !payment.currencyCode().equals(context.currencyCode())) {
                throw PaymentException.conflict("Idempotency-Key was already used for a different payment request");
            }
            return payment;
        }
        if (!context.payable()) {
            throw PaymentException.invalid("The order is not awaiting payment");
        }

        try {
            long id = repository.insertPayment(request.orderId(), provider.code(), provider.createTransactionReference(),
                    key, context.amountMinor(), context.currencyCode());
            return repository.findPayment(id).orElseThrow(PaymentException::notFound);
        } catch (DuplicateKeyException exception) {
            PaymentTransaction payment = repository.findPaymentByIdempotencyKey(key)
                    .orElseThrow(() -> PaymentException.conflict(
                            "An active payment already exists for this order or idempotency key"));
            if (payment.orderId() != request.orderId() || payment.amountMinor() != context.amountMinor()
                    || !payment.currencyCode().equals(context.currencyCode())) {
                throw PaymentException.conflict("Idempotency-Key was already used for a different payment request");
            }
            return payment;
        }
    }

    @Transactional(readOnly = true)
    public PaymentTransaction getPayment(long paymentId, Authentication caller) {
        PaymentTransaction payment = repository.findPayment(paymentId).orElseThrow(PaymentException::notFound);
        if (hasAuthority(caller, "payments.read")) {
            return payment;
        }
        requireAuthority(caller, "ROLE_USER");
        requireAuthority(caller, "orders.read.own");
        var context = orderService.paymentContext(payment.orderId(), caller);
        if (context.ownerId() != subjectId(caller)) {
            throw PaymentException.notFound();
        }
        return payment;
    }

    @Transactional
    public RefundRequest requestRefund(
            long paymentId, PaymentRequests.Refund request, String idempotencyKey, Authentication caller) {
        requireAuthority(caller, "refunds.request");
        requireAuthority(caller, "ROLE_FINANCE");
        String key = requireIdempotencyKey(idempotencyKey);
        var existing = repository.findRefundByIdempotencyKey(key);
        if (existing.isPresent()) {
            RefundRequest refund = existing.get();
            if (refund.paymentTransactionId() != paymentId || refund.amountMinor() != request.amountMinor()
                    || !java.util.Objects.equals(refund.reason(), request.reason())) {
                throw PaymentException.conflict("Idempotency-Key was already used for a different refund request");
            }
            return refund;
        }

        PaymentTransaction payment = repository.findPaymentForUpdate(paymentId).orElseThrow(PaymentException::notFound);
        if (!payment.status().equals("CAPTURED") && !payment.status().equals("PARTIALLY_REFUNDED")) {
            throw PaymentException.invalid("Only captured payments can be refunded");
        }
        long alreadyRequested = repository.sumRefundsForUpdate(paymentId);
        if (request.amountMinor() > payment.amountMinor() - alreadyRequested) {
            throw PaymentException.invalid("Refund amount exceeds the remaining captured amount");
        }
        long refundId = repository.insertRefund(paymentId, key, request.amountMinor(), request.reason());
        RefundRequest refund = repository.findRefund(refundId).orElseThrow(PaymentException::notFound);
        LOGGER.info("staff_refund_requested actor={} paymentId={} refundId={}", caller.getName(), paymentId, refundId);
        return refund;
    }

    @Transactional
    public WebhookResult acceptMockWebhook(byte[] body, String signature) {
        verifyMockSignature(body, signature);
        PaymentRequests.MockWebhook event = parseStrictWebhook(body);
        if (event.eventId() == null || event.eventType() == null || event.providerTransactionId() == null
                || event.amountMinor() == null || event.currencyCode() == null
                || !WEBHOOK_EVENT_TYPES.contains(event.eventType()) || event.amountMinor() <= 0
                || !event.currencyCode().matches("[A-Z]{3}")
                || !event.eventId().matches("[A-Za-z0-9._:-]{1,160}")
                || !event.providerTransactionId().matches("[A-Za-z0-9._:-]{1,128}")) {
            throw PaymentException.invalid("Mock webhook event is invalid");
        }
        if (repository.webhookExists("MOCK", event.eventId())) {
            return new WebhookResult("DUPLICATE");
        }

        try {
            repository.insertWebhook("MOCK", event.eventId(), event.eventType());
        } catch (DuplicateKeyException exception) {
            return new WebhookResult("DUPLICATE");
        }

        PaymentTransaction payment = repository.findPaymentByProviderReference("MOCK", event.providerTransactionId())
                .orElse(null);
        if (payment == null || payment.amountMinor() != event.amountMinor()
                || !payment.currencyCode().equals(event.currencyCode())) {
            repository.markWebhook("MOCK", event.eventId(), "IGNORED");
            return new WebhookResult("IGNORED");
        }

        String target = TARGET_STATES.get(event.eventType());
        if (!isAllowedTransition(payment.status(), target)) {
            repository.markWebhook("MOCK", event.eventId(), "IGNORED");
            return new WebhookResult("IGNORED");
        }
        String failureCode = event.eventType().equals("payment.failed") ? "MOCK_PAYMENT_FAILED" : null;
        if (repository.transitionPayment(payment.id(), payment.status(), target, failureCode) == 0) {
            repository.markWebhook("MOCK", event.eventId(), "IGNORED");
            return new WebhookResult("IGNORED");
        }
        if (!"AUTHORIZED".equals(target)) {
            orderService.updatePaymentStatus(payment.orderId(), target);
        }
        repository.markWebhook("MOCK", event.eventId(), "PROCESSED");
        return new WebhookResult("PROCESSED");
    }

    private static boolean isAllowedTransition(String current, String target) {
        return switch (current) {
            case "PENDING" -> Set.of("AUTHORIZED", "CAPTURED", "FAILED", "CANCELLED").contains(target);
            case "AUTHORIZED" -> Set.of("CAPTURED", "FAILED", "CANCELLED").contains(target);
            case "CAPTURED" -> target.equals("REFUNDED") || target.equals("PARTIALLY_REFUNDED");
            case "PARTIALLY_REFUNDED" -> target.equals("REFUNDED") || target.equals("PARTIALLY_REFUNDED");
            default -> false;
        };
    }

    private void verifyMockSignature(byte[] body, String signature) {
        if (webhookSecret == null || webhookSecret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new PaymentException(HttpStatus.SERVICE_UNAVAILABLE, "MOCK_WEBHOOK_DISABLED",
                    "Mock webhook verification is not configured");
        }
        if (body == null || body.length == 0 || body.length > 16_384 || signature == null
                || !signature.matches("sha256=[0-9a-f]{64}")) {
            throw new PaymentException(HttpStatus.UNAUTHORIZED, "INVALID_WEBHOOK_SIGNATURE",
                    "Mock webhook signature is invalid");
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(webhookSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] expected = ("sha256=" + HexFormat.of().formatHex(mac.doFinal(body)))
                    .getBytes(StandardCharsets.US_ASCII);
            if (!MessageDigest.isEqual(expected, signature.getBytes(StandardCharsets.US_ASCII))) {
                throw new PaymentException(HttpStatus.UNAUTHORIZED, "INVALID_WEBHOOK_SIGNATURE",
                        "Mock webhook signature is invalid");
            }
        } catch (PaymentException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new PaymentException(HttpStatus.INTERNAL_SERVER_ERROR, "WEBHOOK_VERIFICATION_FAILED",
                    "Mock webhook verification failed");
        }
    }

    private static PaymentRequests.MockWebhook parseStrictWebhook(byte[] body) {
        try {
            return WEBHOOK_MAPPER.readValue(body, PaymentRequests.MockWebhook.class);
        } catch (IOException exception) {
            throw PaymentException.invalid("Mock webhook event is malformed");
        }
    }

    private static String requireIdempotencyKey(String key) {
        if (key == null || !key.matches("[A-Za-z0-9._:-]{1,128}")) {
            throw new PaymentException(HttpStatus.BAD_REQUEST, "IDEMPOTENCY_KEY_REQUIRED",
                    "A valid Idempotency-Key header is required");
        }
        return key;
    }

    private static long subjectId(Authentication caller) {
        try {
            return Long.parseUnsignedLong(caller.getName());
        } catch (RuntimeException exception) {
            throw PaymentException.forbidden();
        }
    }

    private static void requireAuthority(Authentication caller, String authority) {
        if (!hasAuthority(caller, authority)) {
            throw PaymentException.forbidden();
        }
    }

    private static boolean hasAuthority(Authentication caller, String authority) {
        return caller != null && caller.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority).anyMatch(authority::equals);
    }

    public record WebhookResult(String status) {
    }
}
