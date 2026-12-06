package com.shopcentral.product.inventory;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.Instant;

import com.shopcentral.product.config.SecurityConfig;
import com.shopcentral.product.inventory.InventoryModels.InventoryView;
import com.shopcentral.product.inventory.InventoryModels.ReservationView;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(InventoryController.class)
@Import(SecurityConfig.class)
class InventoryControllerTest {
    @Autowired
    MockMvc mvc;

    @MockitoBean
    InventoryService inventory;

    @MockitoBean
    JwtDecoder jwtDecoder;

    @Test
    void inventoryReadRequiresSpecificPermission() throws Exception {
        mvc.perform(get("/api/v1/inventory/variants/5")
                        .with(jwt().authorities(() -> "catalog.manage")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

        when(inventory.get(5)).thenReturn(new InventoryView(5, 10, 2, 8, 3, 4));
        mvc.perform(get("/api/v1/inventory/variants/5")
                        .with(jwt().authorities(() -> "inventory.read")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.availableQuantity").value(8));
    }

    @Test
    void reservationRequiresInventoryReservePermission() throws Exception {
        when(inventory.reserve(any())).thenReturn(
                new ReservationView(11, 5, 20, 2, "ACTIVE", Instant.parse("2026-12-06T00:00:00Z")));
        String request = """
                {"variantId":5,"orderId":20,"quantity":2,"expiresAt":"2026-12-06T00:00:00Z"}
                """;

        mvc.perform(post("/api/v1/inventory/reservations")
                        .with(jwt().authorities(() -> "inventory.adjust"))
                        .contentType("application/json").content(request))
                .andExpect(status().isForbidden());

        mvc.perform(post("/api/v1/inventory/reservations")
                        .with(jwt().authorities(() -> "inventory.reserve"))
                        .contentType("application/json").content(request))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.reservationId").value(11));
    }
}
