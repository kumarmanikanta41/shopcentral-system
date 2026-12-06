package com.shopcentral.order.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.shopcentral.order.api.ApiException;
import com.shopcentral.order.client.CartClient;
import com.shopcentral.order.client.DownstreamContracts.CartData;
import com.shopcentral.order.client.DownstreamContracts.CartItem;
import com.shopcentral.order.client.DownstreamContracts.ProductVariant;
import com.shopcentral.order.client.DownstreamContracts.ShippingAddress;
import com.shopcentral.order.client.InventoryClient;
import com.shopcentral.order.client.ProductClient;
import com.shopcentral.order.client.UserClient;
import com.shopcentral.order.model.AddressSnapshot;
import com.shopcentral.order.model.CheckoutCommand;
import com.shopcentral.order.model.CheckoutRecord;
import com.shopcentral.order.model.OrderDetail;
import com.shopcentral.order.model.OrderItemSnapshot;
import com.shopcentral.order.model.OrderPage;
import com.shopcentral.order.model.OrderSearch;
import com.shopcentral.order.model.OrderStatus;
import com.shopcentral.order.model.OrderSummary;
import com.shopcentral.order.model.PaymentContext;
import com.shopcentral.order.store.OrderStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Service
public class OrderService {
    private static final DateTimeFormatter ORDER_DATE =
            DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC);
    private static final Logger LOGGER = LoggerFactory.getLogger(OrderService.class);

    private final OrderStore store;
    private final CartClient cartClient;
    private final ProductClient productClient;
    private final UserClient userClient;
    private final InventoryClient inventoryClient;
    private final Duration idempotencyTtl;

    public OrderService(
            OrderStore store,
            CartClient cartClient,
            ProductClient productClient,
            UserClient userClient,
            InventoryClient inventoryClient,
            @Value("${shopcentral.checkout.idempotency-ttl:PT24H}") Duration idempotencyTtl) {
        this.store = store;
        this.cartClient = cartClient;
        this.productClient = productClient;
        this.userClient = userClient;
        this.inventoryClient = inventoryClient;
        this.idempotencyTtl = idempotencyTtl;
    }

    public CheckoutResult checkout(String subject, String bearerToken, String idempotencyKey, long shippingAddressId) {
        long userId = parseUserId(subject);
        byte[] requestHash = hash("shippingAddressId=" + shippingAddressId);
        Instant now = Instant.now();
        CheckoutRecord previous = store.findCheckout(userId, idempotencyKey).orElse(null);
        if (previous != null && previous.expiresAt().isAfter(now)) {
            if (!MessageDigest.isEqual(previous.requestHash(), requestHash)) {
                throw ApiException.conflict("Idempotency-Key was already used with a different request");
            }
            if (previous.orderId() == null) {
                throw ApiException.conflict("Checkout with this Idempotency-Key is still being processed");
            }
            return new CheckoutResult(store.findOrder(previous.orderId())
                    .orElseThrow(() -> ApiException.conflict("The original checkout order is unavailable")), true);
        }

        CartData cart = cartClient.getCurrentCart(bearerToken);
        validateCart(cart);
        ShippingAddress sourceAddress = userClient.getOwnedShippingAddress(shippingAddressId, bearerToken);
        AddressSnapshot address = addressSnapshot(sourceAddress);

        List<OrderItemSnapshot> items = new ArrayList<>();
        Set<Long> variants = new HashSet<>();
        long subtotal = 0;
        for (CartItem cartItem : cart.items()) {
            if (cartItem == null || cartItem.productVariantId() <= 0 || cartItem.quantity() <= 0
                    || !variants.add(cartItem.productVariantId())) {
                throw ApiException.conflict("Cart contains invalid or duplicate items");
            }
            ProductVariant variant = productClient.getVariant(cartItem.productVariantId(), bearerToken);
            validateVariant(variant, cartItem, cart.currencyCode());
            long lineTotal;
            try {
                lineTotal = Math.multiplyExact((long) cartItem.quantity(), variant.unitPriceMinor());
                subtotal = Math.addExact(subtotal, lineTotal);
            } catch (ArithmeticException exception) {
                throw ApiException.invalid("Checkout total exceeds the supported amount");
            }
            items.add(new OrderItemSnapshot(variant.productId(), variant.productVariantId(),
                    variant.productName(), variant.sku(), cartItem.quantity(), variant.unitPriceMinor(),
                    0, 0, lineTotal));
        }

        CheckoutCommand command = new CheckoutCommand(userId, newOrderNumber(), cart.currencyCode(),
                subtotal, address, List.copyOf(items), idempotencyKey, requestHash, now.plus(idempotencyTtl));
        long orderId;
        try {
            orderId = store.createOrder(command);
        } catch (DuplicateKeyException exception) {
            CheckoutRecord duplicate = store.findCheckout(userId, idempotencyKey).orElse(null);
            if (duplicate == null || !duplicate.expiresAt().isAfter(Instant.now())
                    || !MessageDigest.isEqual(duplicate.requestHash(), requestHash)
                    || duplicate.orderId() == null) {
                throw exception;
            }
            orderId = duplicate.orderId();
            return new CheckoutResult(store.findOrder(orderId)
                    .orElseThrow(() -> ApiException.conflict("The original checkout order is unavailable")), true);
        }
        OrderDetail detail = store.findOwnedOrder(userId, orderId)
                .orElseThrow(() -> ApiException.conflict("The created checkout order could not be loaded"));
        reserveInventoryAndConfirm(userId, orderId, detail);
        detail = store.findOwnedOrder(userId, orderId)
                .orElseThrow(() -> ApiException.conflict("The confirmed checkout order could not be loaded"));
        return new CheckoutResult(detail, false);
    }

    public OrderPage<OrderSummary> listOwned(String subject, int page, int size) {
        return store.findOwnedOrders(parseUserId(subject), page, size);
    }

    public OrderDetail getOwned(String subject, long orderId) {
        return store.findOwnedOrder(parseUserId(subject), orderId)
                .orElseThrow(() -> ApiException.notFound("Order was not found"));
    }

    public PaymentContext paymentContext(String subject, long orderId) {
        OrderSummary order = getOwned(subject, orderId).order();
        boolean payable = order.status() == OrderStatus.PENDING || order.status() == OrderStatus.CONFIRMED;
        return new PaymentContext(order.userId(), order.totalMinor(), order.currencyCode(), payable);
    }

    public OrderDetail getForAdmin(long orderId) {
        return store.findOrder(orderId).orElseThrow(() -> ApiException.notFound("Order was not found"));
    }

    public OrderPage<OrderSummary> search(OrderSearch search) {
        return store.searchOrders(search);
    }

    public OrderDetail cancelOwned(String subject, long orderId, String reason) {
        long userId = parseUserId(subject);
        OrderDetail current = getOwned(subject, orderId);
        if (!current.order().status().mayBeCancelledByCustomer()) {
            throw ApiException.conflict("This order can no longer be cancelled");
        }
        inventoryClient.releaseOrder(orderId);
        store.transition(orderId, userId, userId, OrderStatus.CANCELLED, defaultReason(reason, "Customer cancellation"));
        return getOwned(subject, orderId);
    }

    public OrderDetail cancelForAdmin(String subject, long orderId, String reason) {
        long actorId = parseUserId(subject);
        OrderDetail current = getForAdmin(orderId);
        if (!current.order().status().mayBeCancelledByCustomer()) {
            throw ApiException.conflict("This order can no longer be cancelled");
        }
        inventoryClient.releaseOrder(orderId);
        store.transition(orderId, null, actorId, OrderStatus.CANCELLED, defaultReason(reason, "Administrator cancellation"));
        return getForAdmin(orderId);
    }

    public OrderDetail transition(String subject, long orderId, OrderStatus status, String reason) {
        long actorId = parseUserId(subject);
        OrderDetail current = getForAdmin(orderId);
        if (status != OrderStatus.SHIPPED && status != OrderStatus.DELIVERED) {
            throw ApiException.conflict("Payment and cancellation statuses are managed by their workflows");
        }
        if (!current.order().status().mayTransitionTo(status)) {
            throw ApiException.conflict("The requested order status transition is not allowed");
        }
        store.transition(orderId, null, actorId, status, reason);
        return getForAdmin(orderId);
    }

    public void updateFromPayment(long orderId, String paymentStatus) {
        OrderDetail current = getForAdmin(orderId);
        if ("CAPTURED".equals(paymentStatus)) {
            if (current.order().status() == OrderStatus.PAID) {
                inventoryClient.commitOrder(orderId);
                return;
            }
            if (current.order().status() != OrderStatus.CONFIRMED) {
                throw ApiException.conflict("Only a confirmed order can be marked paid");
            }
            inventoryClient.commitOrder(orderId);
            store.transition(orderId, null, current.order().userId(), OrderStatus.PAID, "Mock payment captured");
            return;
        }
        if ("FAILED".equals(paymentStatus) || "CANCELLED".equals(paymentStatus)) {
            if (current.order().status() == OrderStatus.CANCELLED) {
                inventoryClient.releaseOrder(orderId);
                return;
            }
            if (current.order().status() != OrderStatus.PENDING
                    && current.order().status() != OrderStatus.CONFIRMED) {
                throw ApiException.conflict("This payment outcome cannot change the current order state");
            }
            inventoryClient.releaseOrder(orderId);
            store.transition(orderId, null, current.order().userId(), OrderStatus.CANCELLED,
                    "Mock payment " + paymentStatus.toLowerCase(java.util.Locale.ROOT));
            return;
        }
        throw ApiException.invalid("Unsupported payment status");
    }

    private void reserveInventoryAndConfirm(long userId, long orderId, OrderDetail detail) {
        Instant expiresAt = detail.order().placedAt().plusSeconds(900)
                .truncatedTo(java.time.temporal.ChronoUnit.MICROS);
        try {
            if (!expiresAt.isAfter(Instant.now())) {
                throw ApiException.conflict("The checkout inventory reservation window has expired");
            }
            for (OrderItemSnapshot item : detail.items()) {
                inventoryClient.reserve(item.productVariantId(), orderId, item.quantity(), expiresAt);
            }
            store.transition(orderId, userId, userId, OrderStatus.CONFIRMED, "Checkout inventory reserved");
        } catch (ApiException exception) {
            try {
                inventoryClient.releaseOrder(orderId);
            } catch (ApiException releaseException) {
                LOGGER.error("Unable to release checkout inventory for order {}", orderId, releaseException);
                exception.addSuppressed(releaseException);
            }
            try {
                store.transition(orderId, userId, userId, OrderStatus.CANCELLED,
                        "Checkout inventory reservation failed");
            } catch (ApiException cancelException) {
                LOGGER.error("Unable to cancel checkout order {} after reservation failure", orderId, cancelException);
                exception.addSuppressed(cancelException);
            }
            throw exception;
        }
    }

    private static void validateCart(CartData cart) {
        if (cart == null || cart.items() == null || cart.items().isEmpty()) {
            throw ApiException.conflict("Cannot check out an empty cart");
        }
        if (cart.items().size() > 200 || cart.currencyCode() == null
                || !cart.currencyCode().matches("[A-Z]{3}")) {
            throw ApiException.conflict("Cart data is invalid");
        }
    }

    private static void validateVariant(ProductVariant variant, CartItem cartItem, String cartCurrency) {
        if (variant == null || !variant.active() || !variant.available()
                || variant.productVariantId() != cartItem.productVariantId()
                || variant.productId() <= 0
                || variant.productName() == null || variant.productName().isBlank()
                || variant.productName().length() > 200
                || variant.sku() == null || variant.sku().isBlank() || variant.sku().length() > 64
                || variant.unitPriceMinor() < 0
                || variant.currencyCode() == null || !variant.currencyCode().equals(cartCurrency)) {
            throw ApiException.conflict("A cart item is unavailable or its authoritative product data is invalid");
        }
    }

    private static AddressSnapshot addressSnapshot(ShippingAddress address) {
        if (address == null || blank(address.recipientName()) || address.recipientName().length() > 200
                || blank(address.addressLine1()) || address.addressLine1().length() > 200
                || blank(address.locality()) || address.locality().length() > 120
                || blank(address.postalCode()) || address.postalCode().length() > 32
                || address.countryCode() == null || !address.countryCode().matches("[A-Z]{2}")
                || (address.addressLine2() != null && address.addressLine2().length() > 200)
                || (address.administrativeArea() != null && address.administrativeArea().length() > 120)
                || (address.phoneE164() != null && address.phoneE164().length() > 16)) {
            throw ApiException.conflict("Shipping address data is incomplete or invalid");
        }
        return new AddressSnapshot(address.recipientName(), address.phoneE164(), address.addressLine1(),
                address.addressLine2(), address.locality(), address.administrativeArea(),
                address.postalCode(), address.countryCode());
    }

    private static long parseUserId(String subject) {
        if (subject == null || !subject.matches("[1-9][0-9]*")) {
            throw invalidIdentity();
        }
        try {
            return Long.parseLong(subject);
        } catch (NumberFormatException exception) {
            throw invalidIdentity();
        }
    }

    private static ApiException invalidIdentity() {
        throw new ApiException(org.springframework.http.HttpStatus.FORBIDDEN,
                "INVALID_IDENTITY", "Authenticated identity is not a valid user");
    }

    private static String defaultReason(String reason, String fallback) {
        return reason == null || reason.isBlank() ? fallback : reason.trim();
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static byte[] hash(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is required by the Java runtime", exception);
        }
    }

    private static String newOrderNumber() {
        return "SC" + ORDER_DATE.format(Instant.now()) + UUID.randomUUID().toString()
                .replace("-", "").substring(0, 8).toUpperCase();
    }
}
