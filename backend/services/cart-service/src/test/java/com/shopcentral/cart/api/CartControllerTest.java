package com.shopcentral.cart.api;

import com.shopcentral.cart.config.SecurityConfiguration;
import com.shopcentral.cart.service.CartService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(CartController.class)
@Import({SecurityConfiguration.class, RequestIdFilter.class, ApiExceptionHandler.class, ApiErrorWriter.class})
@TestPropertySource(properties = {
        "shopcentral.security.jwt-secret=cart-test-signing-secret-with-at-least-32-bytes",
        "shopcentral.security.jwt-issuer=shopcentral-auth"
})
class CartControllerTest {
    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CartService cartService;

    @Test
    void getCartUsesJwtSubjectAndReturnsOnlyCartData() throws Exception {
        when(cartService.getCart(42L)).thenReturn(
                new CartView(7L, "USD", List.of(new CartView.CartItemView(11L, 23L, 2))));

        mockMvc.perform(get("/api/v1/cart")
                        .with(jwt().jwt(token -> token.subject("42"))
                                .authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.cartId").value(7))
                .andExpect(jsonPath("$.data.currencyCode").value("USD"))
                .andExpect(jsonPath("$.data.items[0].itemId").value(11))
                .andExpect(jsonPath("$.data.items[0].variantId").value(23))
                .andExpect(jsonPath("$.data.items[0].quantity").value(2))
                .andExpect(jsonPath("$.data.ownerId").doesNotExist())
                .andExpect(jsonPath("$.data.items[0].unitPriceMinor").doesNotExist())
                .andExpect(jsonPath("$.requestId").exists());

        verify(cartService).getCart(42L);
    }

    @Test
    void addItemNeverTakesOwnerOrPriceFromRequest() throws Exception {
        when(cartService.putItem(42L, 23L, 2)).thenReturn(new CartView(7L, "USD", List.of()));

        mockMvc.perform(post("/api/v1/cart/items")
                        .with(jwt().jwt(token -> token.subject("42"))
                                .authorities(new SimpleGrantedAuthority("ROLE_USER")))
                        .contentType("application/json")
                        .content("""
                                {
                                  "ownerId": 999,
                                  "variantId": 23,
                                  "quantity": 2,
                                  "unitPriceMinor": 1,
                                  "total": 1
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.cartId").value(7));

        verify(cartService).putItem(42L, 23L, 2);
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0, 100})
    void rejectsQuantityOutsideBoundWithErrorEnvelope(int quantity) throws Exception {
        mockMvc.perform(post("/api/v1/cart/items")
                        .with(jwt().jwt(token -> token.subject("42"))
                                .authorities(new SimpleGrantedAuthority("ROLE_USER")))
                        .contentType("application/json")
                        .content("{\"variantId\":23,\"quantity\":" + quantity + "}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.error.fieldErrors.quantity").exists());

        verifyNoInteractions(cartService);
    }

    @Test
    void rejectsUnauthenticatedCartRequestsWithErrorEnvelope() throws Exception {
        mockMvc.perform(get("/api/v1/cart"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.requestId").exists());

        verifyNoInteractions(cartService);
    }
}
