package com.shopcentral.order.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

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
import com.shopcentral.order.model.OrderStatus;
import com.shopcentral.order.model.OrderSummary;
import com.shopcentral.order.store.OrderStore;
import com.shopcentral.order.model.PaymentContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {
    @Mock
    private OrderStore store;
    @Mock
    private CartClient cartClient;
    @Mock
    private ProductClient productClient;
    @Mock
    private UserClient userClient;
    @Mock
    private InventoryClient inventoryClient;

    private OrderService service;

    @BeforeEach
    void setUp() {
        service = new OrderService(store, cartClient, productClient, userClient, inventoryClient,
                java.time.Duration.ofHours(24));
    }

    @Test
    void checkoutUsesAuthoritativeVariantPriceAndSameKeyReplaysOriginalOrder() {
        AtomicReference<CheckoutRecord> idempotency = new AtomicReference<>();
        OrderDetail original = orderDetail(44, 7, OrderStatus.PENDING);
        OrderDetail withItems = new OrderDetail(original.order(), original.shippingAddress(),
                List.of(new OrderItemSnapshot(21, 901, "Canvas Bag", "BAG-901", 2, 375, 0, 0, 750)),
                original.history());
        when(store.findCheckout(7, "checkout-1")).thenAnswer(invocation ->
                Optional.ofNullable(idempotency.get()));
        when(cartClient.getCurrentCart("access-token"))
                .thenReturn(new CartData(3, "USD", List.of(new CartItem(9, 901, 2))));
        when(productClient.getVariant(901, "access-token"))
                .thenReturn(new ProductVariant(21, 901, "Canvas Bag", "BAG-901", 375, "USD", true, true));
        when(userClient.getOwnedShippingAddress(50, "access-token"))
                .thenReturn(new ShippingAddress("A. Customer", "+14155550123", "1 Main Street",
                        null, "Town", "CA", "94105", "US"));
        when(store.createOrder(any())).thenAnswer(invocation -> {
            CheckoutCommand command = invocation.getArgument(0);
            idempotency.set(new CheckoutRecord(command.requestHash(), 44L, Instant.now().plusSeconds(3600)));
            return 44L;
        });
        when(store.findOwnedOrder(7, 44)).thenReturn(Optional.of(withItems));
        when(store.findOrder(44)).thenReturn(Optional.of(original));

        CheckoutResult created = service.checkout("7", "access-token", "checkout-1", 50);
        CheckoutResult replay = service.checkout("7", "access-token", "checkout-1", 50);

        assertThat(created.replayed()).isFalse();
        assertThat(replay.replayed()).isTrue();
        assertThat(replay.order()).isEqualTo(original);
        ArgumentCaptor<CheckoutCommand> command = ArgumentCaptor.forClass(CheckoutCommand.class);
        verify(store).createOrder(command.capture());
        assertThat(command.getValue().subtotalMinor()).isEqualTo(750);
        assertThat(command.getValue().items()).containsExactly(new OrderItemSnapshot(
                21, 901, "Canvas Bag", "BAG-901", 2, 375, 0, 0, 750));
        assertThat(command.getValue().shippingAddress()).isEqualTo(new AddressSnapshot(
                "A. Customer", "+14155550123", "1 Main Street", null, "Town", "CA", "94105", "US"));
        verify(cartClient, times(1)).getCurrentCart("access-token");
        verify(inventoryClient).reserve(eq(901L), eq(44L), eq(2), any(Instant.class));
        verify(store).transition(44, 7L, 7L, OrderStatus.CONFIRMED, "Checkout inventory reserved");
    }

    @Test
    void reusedKeyWithDifferentRequestConflictsBeforeCallingDownstream() throws Exception {
        byte[] address50Hash = MessageDigest.getInstance("SHA-256")
                .digest("shippingAddressId=50".getBytes(StandardCharsets.UTF_8));
        when(store.findCheckout(7, "checkout-1"))
                .thenReturn(Optional.of(new CheckoutRecord(address50Hash, 44L, Instant.now().plusSeconds(60))));

        assertThatThrownBy(() -> service.checkout("7", "access-token", "checkout-1", 51))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("different request");
        verifyNoInteractions(cartClient, productClient, userClient, inventoryClient);
    }

    @Test
    void customerCannotReadAnotherUsersOrder() {
        when(store.findOwnedOrder(7, 44)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getOwned("7", 44))
                .isInstanceOf(ApiException.class)
                .hasMessage("Order was not found");
        verify(store).findOwnedOrder(7, 44);
    }

    @Test
    void paymentContextUsesOwnedOrderTotalAndPayableState() {
        when(store.findOwnedOrder(7, 44)).thenReturn(Optional.of(orderDetail(44, 7, OrderStatus.PENDING)));

        assertThat(service.paymentContext("7", 44))
                .isEqualTo(new PaymentContext(7, 750, "USD", true));

        when(store.findOwnedOrder(7, 45)).thenReturn(Optional.of(orderDetail(45, 7, OrderStatus.SHIPPED)));
        assertThat(service.paymentContext("7", 45))
                .isEqualTo(new PaymentContext(7, 750, "USD", false));
    }

    @Test
    void capturedPaymentCommitsReservedStockAndMarksTheOrderPaid() {
        OrderDetail confirmed = orderDetail(44, 7, OrderStatus.CONFIRMED);
        when(store.findOrder(44)).thenReturn(Optional.of(confirmed));

        service.updateFromPayment(44, "CAPTURED");

        verify(inventoryClient).commitOrder(44);
        verify(store).transition(44, null, 7L, OrderStatus.PAID, "Mock payment captured");
    }

    @Test
    void failedPaymentReleasesReservedStockAndCancelsTheOrder() {
        OrderDetail confirmed = orderDetail(44, 7, OrderStatus.CONFIRMED);
        when(store.findOrder(44)).thenReturn(Optional.of(confirmed));

        service.updateFromPayment(44, "FAILED");

        verify(inventoryClient).releaseOrder(44);
        verify(store).transition(44, null, 7L, OrderStatus.CANCELLED, "Mock payment failed");
    }

    @Test
    void failedInventoryReservationReleasesPriorReservationsAndCancelsOrder() {
        OrderDetail detail = new OrderDetail(orderDetail(44, 7, OrderStatus.PENDING).order(), null,
                List.of(new OrderItemSnapshot(21, 901, "Canvas Bag", "BAG-901", 2, 375, 0, 0, 750)),
                List.of());
        when(store.findCheckout(7, "checkout-1")).thenReturn(Optional.empty());
        when(cartClient.getCurrentCart("access-token"))
                .thenReturn(new CartData(3, "USD", List.of(new CartItem(9, 901, 2))));
        when(productClient.getVariant(901, "access-token"))
                .thenReturn(new ProductVariant(21, 901, "Canvas Bag", "BAG-901", 375, "USD", true, true));
        when(userClient.getOwnedShippingAddress(50, "access-token"))
                .thenReturn(new ShippingAddress("A. Customer", null, "1 Main Street",
                        null, "Town", null, "94105", "US"));
        when(store.createOrder(any())).thenReturn(44L);
        when(store.findOwnedOrder(7, 44)).thenReturn(Optional.of(detail));
        doThrow(ApiException.conflict("Insufficient available inventory"))
                .when(inventoryClient).reserve(eq(901L), eq(44L), eq(2), any(Instant.class));

        assertThatThrownBy(() -> service.checkout("7", "access-token", "checkout-1", 50))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("Insufficient available inventory");

        verify(inventoryClient).releaseOrder(44);
        verify(store).transition(44, 7L, 7L, OrderStatus.CANCELLED,
                "Checkout inventory reservation failed");
    }

    @Test
    void simultaneousSameKeyCheckoutReturnsTheCommittedOrder() throws Exception {
        byte[] hash = MessageDigest.getInstance("SHA-256")
                .digest("shippingAddressId=50".getBytes(StandardCharsets.UTF_8));
        OrderDetail original = orderDetail(44, 7, OrderStatus.PENDING);
        when(store.findCheckout(7, "checkout-1"))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(new CheckoutRecord(hash, 44L, Instant.now().plusSeconds(3600))));
        when(cartClient.getCurrentCart("access-token"))
                .thenReturn(new CartData(3, "USD", List.of(new CartItem(9, 901, 1))));
        when(productClient.getVariant(901, "access-token"))
                .thenReturn(new ProductVariant(21, 901, "Canvas Bag", "BAG-901", 375, "USD", true, true));
        when(userClient.getOwnedShippingAddress(50, "access-token"))
                .thenReturn(new ShippingAddress("A. Customer", null, "1 Main Street",
                        null, "Town", null, "94105", "US"));
        when(store.createOrder(any())).thenThrow(new DuplicateKeyException("same idempotency key"));
        when(store.findOrder(44)).thenReturn(Optional.of(original));

        CheckoutResult replay = service.checkout("7", "access-token", "checkout-1", 50);

        assertThat(replay.replayed()).isTrue();
        assertThat(replay.order()).isEqualTo(original);
        verify(store, never()).findOwnedOrder(any(Long.class), any(Long.class));
    }

    private static OrderDetail orderDetail(long id, long userId, OrderStatus status) {
        OrderSummary summary = new OrderSummary(id, "SC20260101ABCDEF12", userId, status,
                "USD", 750, 0, 0, 0, 750, Instant.now());
        return new OrderDetail(summary, null, List.of(), List.of());
    }
}
