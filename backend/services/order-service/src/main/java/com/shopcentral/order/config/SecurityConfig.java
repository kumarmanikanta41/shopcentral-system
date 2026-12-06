package com.shopcentral.order.config;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import com.shopcentral.order.api.ApiError;
import com.shopcentral.order.api.RequestIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.*;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.http.MediaType;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import tools.jackson.databind.ObjectMapper;

@Configuration
public class SecurityConfig {
    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            Converter<Jwt, ? extends AbstractAuthenticationToken> converter,
            ObjectMapper objectMapper) throws Exception {
        AuthenticationEntryPoint entryPoint = (request, response, exception) ->
                writeError(objectMapper, request, response, 401, "UNAUTHORIZED", "Authentication is required");
        AccessDeniedHandler deniedHandler = (request, response, exception) ->
                writeError(objectMapper, request, response, 403, "FORBIDDEN", "Permission denied");
        return http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers("/actuator/health/**", "/actuator/info",
                                "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                        .requestMatchers(HttpMethod.POST, "/internal/api/v1/orders/*/payment-status").permitAll()
                        .requestMatchers(HttpMethod.GET, "/internal/api/v1/orders/*/payment-context")
                            .hasAuthority("orders.read.own")
                        .requestMatchers(HttpMethod.POST, "/api/v1/orders/*/cancel")
                            .hasAuthority("orders.cancel.own")
                        .requestMatchers(HttpMethod.POST, "/api/v1/admin/orders/*/cancel")
                            .hasAuthority("orders.cancel.any")
                        .requestMatchers(HttpMethod.PATCH, "/api/v1/admin/orders/**")
                            .hasAuthority("orders.transition")
                        .requestMatchers(HttpMethod.GET, "/api/v1/admin/orders/**")
                            .hasAuthority("orders.read.any")
                        .requestMatchers(HttpMethod.GET, "/api/v1/orders/**")
                            .hasAuthority("orders.read.own")
                        .requestMatchers(HttpMethod.POST, "/api/v1/orders")
                            .hasAuthority("orders.read.own")
                        .anyRequest().denyAll())
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler(deniedHandler))
                .oauth2ResourceServer(resourceServer -> resourceServer
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(converter))
                        .authenticationEntryPoint(entryPoint))
                .build();
    }

    private static void writeError(
            ObjectMapper mapper, HttpServletRequest request, jakarta.servlet.http.HttpServletResponse response,
            int status, String code, String message) throws java.io.IOException {
        Object value = request.getAttribute(RequestIdFilter.ATTRIBUTE);
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        mapper.writeValue(response.getOutputStream(),
                ApiError.of(code, message, java.util.Map.of(), value == null ? "" : value.toString()));
    }

    @Bean
    JwtDecoder jwtDecoder(@Value("${shopcentral.security.jwt-secret:}") String secret) {
        byte[] keyBytes = secret.getBytes(StandardCharsets.UTF_8);
        if (keyBytes.length < 32) {
            throw new IllegalStateException("JWT_SECRET must contain at least 32 UTF-8 bytes");
        }
        SecretKey key = new SecretKeySpec(keyBytes, "HmacSHA256");
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withSecretKey(key)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        OAuth2TokenValidator<Jwt> issuer = JwtValidators.createDefaultWithIssuer("shopcentral-auth");
        OAuth2TokenValidator<Jwt> requiredClaims = jwt -> {
            Object roles = jwt.getClaims().get("roles");
            Object permissions = jwt.getClaims().get("permissions");
            if (jwt.getSubject() == null || jwt.getSubject().isBlank()
                    || !(roles instanceof Collection<?>) || !(permissions instanceof Collection<?>)) {
                return OAuth2TokenValidatorResult.failure(
                        new OAuth2Error("invalid_token", "Required sub, roles, and permissions claims are missing", null));
            }
            return OAuth2TokenValidatorResult.success();
        };
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(issuer, requiredClaims));
        return decoder;
    }

    @Bean
    Converter<Jwt, AbstractAuthenticationToken> jwtAuthenticationConverter() {
        return jwt -> {
            List<SimpleGrantedAuthority> authorities = new ArrayList<>();
            addStringClaims(jwt, "permissions", authorities, false);
            addStringClaims(jwt, "roles", authorities, true);
            return new JwtAuthenticationToken(jwt, authorities, jwt.getSubject());
        };
    }

    private static void addStringClaims(
            Jwt jwt, String claimName, List<SimpleGrantedAuthority> authorities, boolean role) {
        Object value = jwt.getClaims().get(claimName);
        if (value instanceof Collection<?> values) {
            values.stream()
                    .filter(String.class::isInstance)
                    .map(String.class::cast)
                    .filter(item -> !item.isBlank())
                    .map(item -> role ? (item.startsWith("ROLE_") ? item : "ROLE_" + item) : item)
                    .map(SimpleGrantedAuthority::new)
                    .forEach(authorities::add);
        }
    }
}
