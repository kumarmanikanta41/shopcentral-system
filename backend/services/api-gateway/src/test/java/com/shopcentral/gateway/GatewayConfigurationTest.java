package com.shopcentral.gateway;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.reactive.server.WebTestClient.bindToServer;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DefaultDataBufferFactory;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.server.ServerWebExchange;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.cloud.config.enabled=false",
        "spring.config.import=",
        "spring.profiles.active=test",
        "shopcentral.security.jwt.issuer=shopcentral-auth",
        "shopcentral.security.jwt.secret=shopcentral-local-test-secret-with-32-bytes!"
})
class GatewayConfigurationTest {
    @Autowired
    private RouteLocator routeLocator;

    @LocalServerPort
    private int port;

    @Test
    void routesEveryContractPathToItsLocalServiceWithoutPathFilters() {
        Map<String, RouteContract> expectedRoutes = Map.of(
                "auth-service", new RouteContract("http://localhost:8081", "/api/v1/auth/login"),
                "auth-admin-service", new RouteContract("http://localhost:8081", "/api/v1/admin/users/1/roles"),
                "order-admin-service", new RouteContract("http://localhost:8085", "/api/v1/admin/orders/1/status"),
                "user-service", new RouteContract("http://localhost:8082", "/api/v1/users/me"),
                "product-service", new RouteContract("http://localhost:8083", "/api/v1/products/sku"),
                "inventory-service", new RouteContract("http://localhost:8083", "/api/v1/inventory/sku"),
                "cart-service", new RouteContract("http://localhost:8084", "/api/v1/cart"),
                "order-service", new RouteContract("http://localhost:8085", "/api/v1/orders"),
                "payment-service", new RouteContract("http://localhost:8086", "/api/v1/payments"));

        Map<String, Route> routes = Flux.from(routeLocator.getRoutes())
                .collectMap(Route::getId)
                .block();

        assertThat(routes).containsOnlyKeys(expectedRoutes.keySet());
        expectedRoutes.forEach((routeId, contract) -> {
            Route route = routes.get(routeId);
            assertThat(route.getUri().toString()).isEqualTo(contract.uri());
            ServerWebExchange exchange = org.springframework.mock.web.server
                    .MockServerWebExchange.from(org.springframework.mock.http.server.reactive
                            .MockServerHttpRequest.get(contract.path()).build());
            assertThat(Mono.from(route.getPredicate().apply(exchange)).block()).isTrue();
        });
        assertThat(routes.values())
                .allSatisfy(route -> assertThat(route.getFilters()).isEmpty());
    }

    @Test
    void servesHealthAndReturnsSafeRequestIds() {
        WebTestClient client = bindToServer().baseUrl("http://localhost:" + port).build();
        client.get().uri("/actuator/health")
                .header("X-Request-ID", "health-check-01")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().valueEquals("X-Request-ID", "health-check-01")
                .expectBody().jsonPath("$.status").isEqualTo("UP");

        client.get().uri("/actuator/health")
                .header("X-Request-ID", "bad/id")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().valueMatches("X-Request-ID", "[0-9a-f-]{36}");

        client.get().uri("/actuator/health")
                .header("Authorization", "Bearer invalid-token")
                .exchange()
                .expectStatus().isUnauthorized();
    }

    @Test
    void rejectsRequestsAboveTheConfiguredBodyLimitBeforeRouting() {
        WebTestClient client = bindToServer().baseUrl("http://localhost:" + port).build();
        byte[] oversizedBody = new byte[1_048_577];

        client.post().uri("/api/v1/products/test")
                .bodyValue(oversizedBody)
                .exchange()
                .expectStatus().isEqualTo(413)
                .expectBody().jsonPath("$.error").isEqualTo("request_too_large");

        Flux<DataBuffer> chunkedBody = Flux.just(DefaultDataBufferFactory.sharedInstance.wrap(oversizedBody));
        client.post().uri("/api/v1/products/test")
                .body(chunkedBody, DataBuffer.class)
                .exchange()
                .expectStatus().isEqualTo(413)
                .expectBody().jsonPath("$.error").isEqualTo("request_too_large");
    }

    @Test
    void allowsOnlyConfiguredLocalCorsOrigins() {
        WebTestClient client = bindToServer().baseUrl("http://localhost:" + port).build();
        client.options().uri("/api/v1/products/test")
                .header("Origin", "http://localhost:5173")
                .header("Access-Control-Request-Method", "POST")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().valueEquals("Access-Control-Allow-Origin", "http://localhost:5173");

        client.options().uri("/api/v1/products/test")
                .header("Origin", "https://untrusted.example")
                .header("Access-Control-Request-Method", "POST")
                .exchange()
                .expectHeader().doesNotExist("Access-Control-Allow-Origin");
    }

    private record RouteContract(String uri, String path) { }
}
