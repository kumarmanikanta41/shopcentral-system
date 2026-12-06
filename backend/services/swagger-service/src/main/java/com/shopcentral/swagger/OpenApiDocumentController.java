package com.shopcentral.swagger;

import java.net.URI;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

@RestController
@RequestMapping("/openapi")
class OpenApiDocumentController {
    private static final Logger logger = LoggerFactory.getLogger(OpenApiDocumentController.class);

    private final RestClient restClient;
    private final SwaggerProperties properties;
    private final ObjectMapper objectMapper;

    OpenApiDocumentController(
            RestClient openApiRestClient, SwaggerProperties properties, ObjectMapper objectMapper) {
        this.restClient = openApiRestClient;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @GetMapping(value = "/{service}", produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<String> getOpenApiDocument(@PathVariable String service) {
        URI serviceUrl = properties.services().get(service);
        if (serviceUrl == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown API service");
        }

        String document;
        try {
            URI specUrl = URI.create(serviceUrl.toString().replaceAll("/+$", "") + "/v3/api-docs");
            document = restClient.get()
                    .uri(specUrl)
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(String.class);
        } catch (RestClientException exception) {
            logger.warn("Could not retrieve OpenAPI document for configured service '{}'", service, exception);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "OpenAPI document is unavailable for " + service, exception);
        }

        if (document == null || document.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "OpenAPI document is empty for " + service);
        }

        try {
            JsonNode parsedDocument = objectMapper.readTree(document);
            if (!(parsedDocument instanceof ObjectNode openApiDocument)) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                        "OpenAPI document has an invalid format for " + service);
            }
            ArrayNode servers = objectMapper.createArrayNode();
            servers.addObject().put("url", properties.gatewayUrl().toString());
            openApiDocument.set("servers", servers);
            return ResponseEntity.ok()
                    .contentType(MediaType.APPLICATION_JSON)
                    .cacheControl(CacheControl.noStore())
                    .body(objectMapper.writeValueAsString(openApiDocument));
        } catch (JacksonException exception) {
            logger.warn("OpenAPI document from configured service '{}' was not valid JSON", service, exception);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                    "OpenAPI document is invalid for " + service, exception);
        }
    }
}
