package com.shopcentral.order.client;

import com.shopcentral.order.api.ApiException;
import com.shopcentral.order.client.DownstreamContracts.DataEnvelope;
import com.shopcentral.order.client.DownstreamContracts.ProductVariant;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class RestProductClient implements ProductClient {
    private final RestClient restClient;

    public RestProductClient(
            RestClient.Builder builder,
            JdkClientHttpRequestFactory requestFactory,
            @org.springframework.beans.factory.annotation.Value("${shopcentral.downstream.product-base-url}") String baseUrl) {
        this.restClient = builder.requestFactory(requestFactory).baseUrl(baseUrl).build();
    }

    @Override
    public ProductVariant getVariant(long variantId, String bearerToken) {
        try {
            DataEnvelope<ProductVariant> response = restClient.get()
                    .uri("/api/v1/products/variants/{id}", variantId)
                    .headers(headers -> RestCartClient.addBearer(headers, bearerToken))
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() { });
            if (response == null || response.data() == null) {
                throw ApiException.downstream("Product service returned an empty variant response");
            }
            return response.data();
        } catch (HttpClientErrorException exception) {
            if (exception.getStatusCode() == HttpStatus.NOT_FOUND) {
                throw ApiException.conflict("A cart item is no longer available");
            }
            throw ApiException.downstream("Product service is unavailable");
        } catch (RestClientException exception) {
            throw ApiException.downstream("Product service is unavailable");
        }
    }
}
