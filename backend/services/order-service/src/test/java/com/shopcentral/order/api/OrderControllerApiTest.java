package com.shopcentral.order.api;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.Instant;
import java.util.List;

import com.shopcentral.order.model.OrderDetail;
import com.shopcentral.order.model.OrderStatus;
import com.shopcentral.order.model.OrderSummary;
import com.shopcentral.order.service.CheckoutResult;
import com.shopcentral.order.service.OrderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.web.method.annotation.AuthenticationPrincipalArgumentResolver;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

@ExtendWith(MockitoExtension.class)
class OrderControllerApiTest {
    @Mock
    private OrderService orders;

    private MockMvc mvc;
    private final Jwt jwt = Jwt.withTokenValue("test-access-token")
            .header("alg", "HS256")
            .subject("7")
            .issuedAt(Instant.now())
            .expiresAt(Instant.now().plusSeconds(600))
            .build();

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new OrderController(orders), new AdminOrderController(orders))
                .setControllerAdvice(new ApiExceptionHandler())
                .setCustomArgumentResolvers(new AuthenticationPrincipalArgumentResolver())
                .build();
        SecurityContextHolder.getContext().setAuthentication(createAuthentication("orders.read.own"));
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void customerDetailApiUsesJwtSubjectForOwnership() throws Exception {
        OrderDetail detail = orderDetail();
        when(orders.getOwned("7", 44)).thenReturn(detail);

        mvc.perform(get("/api/v1/orders/44"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.order.id").value(44))
                .andExpect(jsonPath("$.data.order.userId").value(7));

        verify(orders).getOwned("7", 44);
    }

    @Test
    void checkoutApiRequiresAndForwardsIdempotencyKey() throws Exception {
        OrderDetail detail = orderDetail();
        when(orders.checkout("7", "test-access-token", "checkout-abc", 50))
                .thenReturn(new CheckoutResult(detail, false));

        mvc.perform(post("/api/v1/orders")
                        .header("Idempotency-Key", "checkout-abc")
                        .contentType("application/json")
                        .content("{\"shippingAddressId\":50}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.order.id").value(44));

        verify(orders).checkout("7", "test-access-token", "checkout-abc", 50);
    }

    @Test
    void adminTransitionApiAttributesChangeToJwtSubject() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(createAuthentication("orders.transition"));
        when(orders.transition("7", 44, OrderStatus.CONFIRMED, "validated"))
                .thenReturn(orderDetail());

        mvc.perform(patch("/api/v1/admin/orders/44/status")
                        .contentType("application/json")
                        .content("{\"status\":\"CONFIRMED\",\"reason\":\"validated\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.order.id").value(44));

        verify(orders).transition("7", 44, OrderStatus.CONFIRMED, "validated");
    }

    private UsernamePasswordAuthenticationToken createAuthentication(String permission) {
        return new UsernamePasswordAuthenticationToken(jwt, "N/A",
                List.of(new SimpleGrantedAuthority(permission)));
    }

    private static OrderDetail orderDetail() {
        return new OrderDetail(new OrderSummary(44, "SC20260101ABCDEF12", 7,
                OrderStatus.PENDING, "USD", 750, 0, 0, 0, 750,
                Instant.parse("2026-01-01T10:00:00Z")), null, List.of(), List.of());
    }
}
