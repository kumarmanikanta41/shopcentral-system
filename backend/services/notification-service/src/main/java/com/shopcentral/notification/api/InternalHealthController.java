package com.shopcentral.notification.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@Tag(name = "Internal health")
@OpenAPIDefinition(info = @Info(
        title = "ShopCentral Internal Notification Service",
        version = "1.0"
))
public class InternalHealthController {
    @GetMapping("/internal/health")
    @Operation(summary = "Check that the notification service is running")
    public Map<String, String> health() {
        return Map.of("status", "UP");
    }
}
