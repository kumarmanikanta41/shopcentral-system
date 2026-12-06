package com.shopcentral.order.client;

import com.shopcentral.order.api.ApiException;
import com.shopcentral.order.client.DownstreamContracts.ShippingAddress;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class RestUserClient implements UserClient {
    private final RestClient restClient;

    public RestUserClient(
            RestClient.Builder builder,
            JdkClientHttpRequestFactory requestFactory,
            @org.springframework.beans.factory.annotation.Value("${shopcentral.downstream.user-base-url}") String baseUrl) {
        this.restClient = builder.requestFactory(requestFactory).baseUrl(baseUrl).build();
    }

    @Override
    public ShippingAddress getOwnedShippingAddress(long addressId, String bearerToken) {
        try {
            ShippingAddress response = restClient.get()
                    .uri("/api/v1/users/me/addresses/{id}", addressId)
                    .headers(headers -> RestCartClient.addBearer(headers, bearerToken))
                    .retrieve()
                    .body(ShippingAddress.class);
            if (response == null) {
                throw ApiException.downstream("User service returned an empty address response");
            }
            return response;
        } catch (HttpClientErrorException exception) {
            if (exception.getStatusCode() == HttpStatus.NOT_FOUND) {
                throw ApiException.notFound("Shipping address was not found");
            }
            throw ApiException.downstream("User service is unavailable");
        } catch (RestClientException exception) {
            throw ApiException.downstream("User service is unavailable");
        }
    }
}
