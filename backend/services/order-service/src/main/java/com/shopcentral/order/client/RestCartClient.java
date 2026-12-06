package com.shopcentral.order.client;

import com.shopcentral.order.api.ApiException;
import com.shopcentral.order.client.DownstreamContracts.CartData;
import com.shopcentral.order.client.DownstreamContracts.DataEnvelope;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class RestCartClient implements CartClient {
    private final RestClient restClient;

    public RestCartClient(
            RestClient.Builder builder,
            JdkClientHttpRequestFactory requestFactory,
            @org.springframework.beans.factory.annotation.Value("${shopcentral.downstream.cart-base-url}") String baseUrl) {
        this.restClient = builder.requestFactory(requestFactory).baseUrl(baseUrl).build();
    }

    @Override
    public CartData getCurrentCart(String bearerToken) {
        try {
            DataEnvelope<CartData> response = restClient.get()
                    .uri("/api/v1/cart")
                    .headers(headers -> addBearer(headers, bearerToken))
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() { });
            if (response == null || response.data() == null) {
                throw ApiException.downstream("Cart service returned an empty cart response");
            }
            return response.data();
        } catch (RestClientException exception) {
            throw ApiException.downstream("Cart service is unavailable");
        }
    }

    static void addBearer(HttpHeaders headers, String bearerToken) {
        if (bearerToken != null && !bearerToken.isBlank()) {
            headers.setBearerAuth(bearerToken);
        }
    }
}
