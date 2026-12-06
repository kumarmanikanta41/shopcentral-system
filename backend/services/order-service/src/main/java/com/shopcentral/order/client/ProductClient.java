package com.shopcentral.order.client;

import com.shopcentral.order.client.DownstreamContracts.ProductVariant;

public interface ProductClient {
    ProductVariant getVariant(long variantId, String bearerToken);
}
