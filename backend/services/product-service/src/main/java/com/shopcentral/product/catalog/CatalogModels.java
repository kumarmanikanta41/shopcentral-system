package com.shopcentral.product.catalog;

import java.util.List;

public final class CatalogModels {
    private CatalogModels() {}

    public record ProductSummary(Long id, String name, String slug, String description,
                                 Long priceMinor, String currencyCode, boolean available) {}

    public record ProductPage(List<ProductSummary> items, int page, int size,
                              long totalElements, int totalPages) {}

    public record CategorySummary(Long id, String name, String slug) {}

    public record VariantView(Long variantId, String sku, Long unitPriceMinor, String currencyCode,
                              boolean active, int onHandQuantity, int reservedQuantity,
                              int availableQuantity) {}

    public record ProductDetail(Long id, String name, String slug, String description, String status,
                                List<CategorySummary> categories, List<VariantView> variants) {}

    public record CheckoutVariant(Long productId, Long variantId, String productName, String sku,
                                  Long unitPriceMinor, String currencyCode, boolean active, boolean available) {}
}
