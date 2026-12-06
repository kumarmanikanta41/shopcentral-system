package com.shopcentral.payment.integration;

import com.shopcentral.payment.domain.PaymentException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class HttpOrderServiceClient implements OrderServiceClient {
    private final RestClient restClient;
    private final String internalServiceToken;

    public HttpOrderServiceClient(
            RestClient.Builder builder,
            @Value("${shopcentral.services.order.base-url}") String orderServiceUrl,
            @Value("${shopcentral.services.order.internal-service-token:}") String internalServiceToken) {
        this.restClient = builder.baseUrl(orderServiceUrl).build();
        this.internalServiceToken = internalServiceToken;
    }

    @Override
    public PaymentContext paymentContext(long orderId, Authentication authentication) {
        if (!(authentication instanceof JwtAuthenticationToken jwtAuthentication)) {
            throw PaymentException.dependencyUnavailable();
        }
        try {
            PaymentContext context = restClient.get()
                    .uri("/internal/api/v1/orders/{orderId}/payment-context", orderId)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtAuthentication.getToken().getTokenValue())
                    .retrieve()
                    .body(PaymentContext.class);
            if (context == null || context.ownerId() <= 0 || context.amountMinor() <= 0
                    || context.currencyCode() == null || !context.currencyCode().matches("[A-Z]{3}")) {
                throw PaymentException.dependencyUnavailable();
            }
            return context;
        } catch (RestClientException exception) {
            throw PaymentException.dependencyUnavailable();
        }
    }

    @Override
    public void updatePaymentStatus(long orderId, String status) {
        try {
            restClient.post()
                    .uri("/internal/api/v1/orders/{orderId}/payment-status", orderId)
                    .header("X-Internal-Service-Token", internalServiceToken)
                    .body(new PaymentStatusRequest(status))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException exception) {
            throw PaymentException.dependencyUnavailable();
        }
    }

    private record PaymentStatusRequest(String status) {
    }
}
