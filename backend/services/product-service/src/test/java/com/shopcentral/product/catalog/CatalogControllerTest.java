package com.shopcentral.product.catalog;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.List;

import com.shopcentral.product.config.SecurityConfig;
import com.shopcentral.product.catalog.CatalogModels.ProductPage;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(CatalogController.class)
@Import({SecurityConfig.class})
class CatalogControllerTest {
    @Autowired
    MockMvc mvc;

    @MockitoBean
    CatalogService catalog;

    @MockitoBean
    JwtDecoder jwtDecoder;

    @Test
    void publicCatalogReturnsPageEnvelope() throws Exception {
        when(catalog.list(anyInt(), anyInt(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(new ProductPage(List.of(), 0, 20, 0, 0));

        mvc.perform(get("/api/v1/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.page").value(0))
                .andExpect(jsonPath("$.data.size").value(20))
                .andExpect(jsonPath("$.requestId").isNotEmpty());
    }

    @Test
    void rejectsPageSizesAboveOneHundred() throws Exception {
        mvc.perform(get("/api/v1/products").param("size", "101"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));
    }

    @Test
    void catalogMutationRequiresExplicitPermission() throws Exception {
        mvc.perform(post("/api/v1/products"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("UNAUTHORIZED"));

        mvc.perform(post("/api/v1/products")
                        .with(jwt().authorities(() -> "ROLE_ADMIN")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    @Test
    void catalogMutationSucceedsWithCatalogPermission() throws Exception {
        when(catalog.create(any())).thenReturn(null);

        mvc.perform(post("/api/v1/products")
                        .with(jwt().authorities(() -> "catalog.manage"))
                        .contentType("application/json")
                        .content("""
                                {
                                  "name":"Test product",
                                  "slug":"test-product",
                                  "categoryIds":[1],
                                  "variants":[{"sku":"TEST-1","unitPriceMinor":1234,"currencyCode":"USD"}]
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.timestamp").isNotEmpty());
        verify(catalog).create(any());
    }

    @Test
    void variantCheckoutLookupIsPublicAndUsesRequiredContract() throws Exception {
        when(catalog.getCheckoutVariant(7)).thenReturn(
                new CatalogModels.CheckoutVariant(3L, 7L, "Product", "SKU-7", 1234L, "USD", true, false));

        mvc.perform(get("/api/v1/products/variants/7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.productId").value(3))
                .andExpect(jsonPath("$.data.variantId").value(7))
                .andExpect(jsonPath("$.data.unitPriceMinor").value(1234))
                .andExpect(jsonPath("$.data.available").value(false));
    }
}
