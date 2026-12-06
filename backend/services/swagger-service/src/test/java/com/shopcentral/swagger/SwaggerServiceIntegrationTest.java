package com.shopcentral.swagger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
class SwaggerServiceIntegrationTest {
    private static final AtomicInteger upstreamStatus = new AtomicInteger(200);
    private static HttpServer upstream;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @BeforeAll
    static void startUpstream() throws IOException {
        upstream = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        upstream.createContext("/v3/api-docs", exchange -> {
            int status = upstreamStatus.get();
            byte[] body = (status == 200
                    ? "{\"openapi\":\"3.1.0\",\"info\":{\"title\":\"Auth API\"}}"
                    : "{\"error\":\"unavailable\"}").getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, body.length);
            try (var responseBody = exchange.getResponseBody()) {
                responseBody.write(body);
            }
        });
        upstream.start();
    }

    @AfterAll
    static void stopUpstream() {
        if (upstream != null) {
            upstream.stop(0);
        }
    }

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("shopcentral.swagger.services.auth",
                () -> "http://127.0.0.1:" + upstream.getAddress().getPort());
        registry.add("shopcentral.swagger.gateway-url", () -> "http://localhost:8080");
    }

    @Test
    void requiresAuthenticationForSwaggerUiAndSpecProxy() throws Exception {
        mockMvc.perform(get("/swagger-ui/index.html"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/swagger-ui/index.html")
                        .with(httpBasic("swagger-test", "swagger-test-password")))
                .andExpect(status().isOk());
        mockMvc.perform(get("/openapi/auth"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void servesAuthenticatedAggregatedSpecWithGatewayAsTryItOutTarget() throws Exception {
        upstreamStatus.set(200);
        MvcResult result = mockMvc.perform(get("/openapi/auth")
                        .with(httpBasic("swagger-test", "swagger-test-password")))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode document = objectMapper.readTree(result.getResponse().getContentAsString());
        assertThat(document.path("info").path("title").asText()).isEqualTo("Auth API");
        assertThat(document.path("servers").get(0).path("url").asText())
                .isEqualTo("http://localhost:8080");
        assertThat(result.getResponse().getHeader("Cache-Control")).contains("no-store");
    }

    @Test
    void rejectsUnknownServicesAndReportsUnavailableUpstreams() throws Exception {
        mockMvc.perform(get("/openapi/unknown")
                        .with(httpBasic("swagger-test", "swagger-test-password")))
                .andExpect(status().isNotFound());

        upstreamStatus.set(503);
        try {
            mockMvc.perform(get("/openapi/auth")
                            .with(httpBasic("swagger-test", "swagger-test-password")))
                    .andExpect(status().isBadGateway());
        } finally {
            upstreamStatus.set(200);
        }
    }
}
