package com.shopcentral.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK, properties = {
        "spring.profiles.active=native",
        "spring.security.user.name=config-test-client",
        "spring.security.user.password=config-test-password",
        "spring.cloud.config.server.overrides.shopcentral.database.auth.password=config-test-db-password",
        "spring.cloud.config.server.overrides.shopcentral.database.user.password=config-test-db-password",
        "spring.cloud.config.server.overrides.shopcentral.database.product.password=config-test-db-password",
        "spring.cloud.config.server.overrides.shopcentral.database.cart.password=config-test-db-password",
        "spring.cloud.config.server.overrides.shopcentral.database.order.password=config-test-db-password",
        "spring.cloud.config.server.overrides.shopcentral.database.payment.password=config-test-db-password",
        "spring.cloud.config.server.overrides.shopcentral.database.migration.password=config-test-db-password",
        "spring.cloud.config.server.overrides.shopcentral.secrets.jwt-signing-key=config-test-jwt-signing-key",
        "spring.cloud.config.server.overrides.shopcentral.secrets.internal-service-token=config-test-internal-token",
        "spring.cloud.config.server.overrides.shopcentral.secrets.mock-webhook-secret=config-test-webhook-secret"
})
@AutoConfigureMockMvc
class ConfigServerIntegrationTest {
    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void requiresAuthenticationAndServesProfileSpecificServiceConfiguration() throws Exception {
        mockMvc.perform(get("/auth-service/dev"))
                .andExpect(status().isUnauthorized());

        JsonNode dev = readConfig(mockMvc.perform(get("/auth-service/dev")
                .with(httpBasic("config-test-client", "config-test-password")))
                .andExpect(status().isOk())
                .andReturn());
        JsonNode prod = readConfig(mockMvc.perform(get("/auth-service/prod")
                .with(httpBasic("config-test-client", "config-test-password")))
                .andExpect(status().isOk())
                .andReturn());
        JsonNode swagger = readConfig(mockMvc.perform(get("/shopcentral-swagger-service/dev")
                .with(httpBasic("config-test-client", "config-test-password")))
                .andExpect(status().isOk())
                .andReturn());
        JsonNode qaSwagger = readConfig(mockMvc.perform(get("/shopcentral-swagger-service/qa")
                .with(httpBasic("config-test-client", "config-test-password")))
                .andExpect(status().isOk())
                .andReturn());

        assertThat(property(dev, "server.port").asInt()).isEqualTo(8081);
        assertThat(property(dev, "spring.datasource.url").asText())
                .contains("${shopcentral.database.host}:3306/shopcentral_auth_schema");
        assertThat(property(dev, "shopcentral.database.host").asText()).isEqualTo("localhost");
        assertThat(property(dev, "spring.datasource.password").asText())
                .isEqualTo("${shopcentral.database.auth.password}");
        assertThat(property(dev, "shopcentral.database.auth.password").asText())
                .isEqualTo("config-test-db-password");
        assertThat(property(dev, "springdoc.api-docs.enabled").asText())
                .isEqualTo("${shopcentral.openapi.api-docs-enabled:true}");
        assertThat(property(dev, "springdoc.swagger-ui.enabled").asBoolean()).isFalse();
        assertThat(property(dev, "security.jwt.access-token-ttl-seconds").asInt()).isEqualTo(900);
        assertThat(property(prod, "security.jwt.access-token-ttl-seconds").asInt()).isEqualTo(300);
        assertThat(property(prod, "shopcentral.database.auth.password").asText())
                .isEqualTo("config-test-db-password");
        assertThat(property(swagger, "server.port").asText()).isEqualTo("${SWAGGER_SERVICE_PORT:8090}");
        assertThat(property(swagger, "springdoc.swagger-ui.enabled").asBoolean()).isTrue();
        assertThat(property(swagger, "springdoc.swagger-ui.urls[0].url").asText()).isEqualTo("/openapi/auth");
        assertThat(property(swagger, "shopcentral.swagger.services.auth").asText())
                .isEqualTo("${shopcentral.services.auth}");
        assertThat(property(qaSwagger, "shopcentral.swagger.gateway-url").asText())
                .contains("SHOPCENTRAL_QA_GATEWAY_PUBLIC_URL");

        for (String service : new String[] {
                "auth-service", "shopcentral-user-service", "product-service",
                "cart-service", "order-service", "payment-service"
        }) {
            JsonNode serviceConfig = readConfig(mockMvc.perform(get("/" + service + "/dev")
                    .with(httpBasic("config-test-client", "config-test-password")))
                    .andExpect(status().isOk())
                    .andReturn());
            assertThat(property(serviceConfig, "springdoc.swagger-ui.enabled").asBoolean())
                    .as("Swagger UI must only be hosted by swagger-service: %s", service)
                    .isFalse();
        }
    }

    private JsonNode readConfig(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private static JsonNode property(JsonNode response, String name) {
        for (JsonNode source : response.path("propertySources")) {
            JsonNode value = source.path("source").path(name);
            if (!value.isMissingNode()) {
                return value;
            }
        }
        throw new AssertionError("Missing Config Server property: " + name);
    }
}
