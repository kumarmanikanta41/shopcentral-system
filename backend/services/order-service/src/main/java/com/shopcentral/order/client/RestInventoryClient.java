package com.shopcentral.order.client;

import java.time.Instant;
import java.util.List;

import com.shopcentral.order.api.ApiException;
import com.shopcentral.order.client.DownstreamContracts.DataEnvelope;
import com.shopcentral.order.client.DownstreamContracts.InventoryReservation;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class RestInventoryClient implements InventoryClient {
    private static final String INTERNAL_TOKEN_HEADER = "X-Internal-Service-Token";

    private final RestClient restClient;
    private final String internalServiceToken;

    public RestInventoryClient(
            RestClient.Builder builder,
            JdkClientHttpRequestFactory requestFactory,
            @Value("${shopcentral.downstream.product-base-url}") String baseUrl,
            @Value("${shopcentral.downstream.internal-service-token:}") String internalServiceToken) {
        this.restClient = builder.requestFactory(requestFactory).baseUrl(baseUrl).build();
        this.internalServiceToken = internalServiceToken;
    }

    @Override
    public void reserve(long variantId, long orderId, int quantity, Instant expiresAt) {
        try {
            DataEnvelope<InventoryReservation> response = restClient.post()
                    .uri("/internal/api/v1/inventory/reservations")
                    .header(INTERNAL_TOKEN_HEADER, internalServiceToken)
                    .body(new ReservationRequest(variantId, orderId, quantity, expiresAt))
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() { });
            if (response == null || response.data() == null
                    || response.data().variantId() != variantId
                    || response.data().orderId() != orderId
                    || response.data().quantity() != quantity
                    || !"ACTIVE".equals(response.data().status())) {
                throw ApiException.downstream("Inventory service returned an invalid reservation response");
            }
        } catch (RestClientException exception) {
            throw ApiException.downstream("Inventory service could not reserve checkout stock");
        }
    }

    @Override
    public void commitOrder(long orderId) {
        updateOrderReservations(orderId, "commit");
    }

    @Override
    public void releaseOrder(long orderId) {
        updateOrderReservations(orderId, "release");
    }

    private void updateOrderReservations(long orderId, String operation) {
        try {
            DataEnvelope<List<InventoryReservation>> response = restClient.post()
                    .uri("/internal/api/v1/inventory/orders/{orderId}/reservations/{operation}",
                            orderId, operation)
                    .header(INTERNAL_TOKEN_HEADER, internalServiceToken)
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() { });
            if (response == null || response.data() == null) {
                throw ApiException.downstream("Inventory service returned an invalid reservation response");
            }
        } catch (RestClientException exception) {
            throw ApiException.downstream("Inventory service could not " + operation + " checkout reservations");
        }
    }

    private record ReservationRequest(long variantId, long orderId, int quantity, Instant expiresAt) {
    }
}
