package com.shopcentral.swagger;

import java.net.URI;
import java.util.Map;
import java.util.Objects;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@ConfigurationProperties(prefix = "shopcentral.swagger")
@Validated
public record SwaggerProperties(Map<String, URI> services, URI gatewayUrl) {
    public SwaggerProperties {
        services = Map.copyOf(Objects.requireNonNull(services, "Swagger service URLs are required"));
        requireHttpUri(gatewayUrl, "Gateway URL");
        services.forEach((name, uri) -> requireHttpUri(uri, "Service URL for " + name));
    }

    private static void requireHttpUri(URI uri, String propertyName) {
        if (uri == null
                || !("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                || uri.getHost() == null
                || uri.getRawUserInfo() != null
                || uri.getQuery() != null
                || uri.getFragment() != null) {
            throw new IllegalArgumentException(propertyName + " must be an absolute HTTP(S) URL without credentials");
        }
    }
}
