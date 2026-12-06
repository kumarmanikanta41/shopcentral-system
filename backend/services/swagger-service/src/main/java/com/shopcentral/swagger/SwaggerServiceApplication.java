package com.shopcentral.swagger;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class SwaggerServiceApplication {
    public static void main(String[] args) {
        SpringApplication.run(SwaggerServiceApplication.class, args);
    }
}
