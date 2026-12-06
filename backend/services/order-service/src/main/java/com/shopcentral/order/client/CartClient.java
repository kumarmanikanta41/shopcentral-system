package com.shopcentral.order.client;

import com.shopcentral.order.client.DownstreamContracts.CartData;

public interface CartClient {
    CartData getCurrentCart(String bearerToken);
}
