package com.shopcentral.order.client;

import com.shopcentral.order.client.DownstreamContracts.ShippingAddress;

public interface UserClient {
    ShippingAddress getOwnedShippingAddress(long addressId, String bearerToken);
}
