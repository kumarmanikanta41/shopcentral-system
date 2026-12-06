package com.shopcentral.auth.security;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class JwtService {

    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final Base64.Encoder ENCODER = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder DECODER = Base64.getUrlDecoder();

    private final ObjectMapper objectMapper;
    private final byte[] secret;
    private final String issuer;
    private final long ttlSeconds;

    public JwtService(
            ObjectMapper objectMapper,
            @Value("${security.jwt.secret}") String secret,
            @Value("${security.jwt.issuer:shopcentral-auth}") String issuer,
            @Value("${security.jwt.access-token-ttl-seconds:900}") long ttlSeconds) {
        this.objectMapper = objectMapper;
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
        this.issuer = issuer;
        this.ttlSeconds = ttlSeconds;
        if (this.secret.length < 32) {
            throw new IllegalStateException("JWT_SECRET must contain at least 32 UTF-8 bytes");
        }
        if (ttlSeconds < 60 || ttlSeconds > 900) {
            throw new IllegalStateException("JWT access-token TTL must be between 60 and 900 seconds");
        }
    }

    public String issue(String subject, List<String> roles, List<String> permissions) {
        Instant now = Instant.now();
        Map<String, Object> header = Map.of("alg", "HS256", "typ", "JWT");
        Map<String, Object> claims = Map.of(
                "sub", subject,
                "roles", roles,
                "permissions", permissions,
                "iss", issuer,
                "iat", now.getEpochSecond(),
                "exp", now.plusSeconds(ttlSeconds).getEpochSecond());
        try {
            String unsigned = encodeJson(header) + "." + encodeJson(claims);
            return unsigned + "." + ENCODER.encodeToString(sign(unsigned));
        } catch (Exception exception) {
            throw new IllegalStateException("Could not issue access token", exception);
        }
    }

    public AuthPrincipal verify(String token) {
        try {
            String[] parts = token.split("\\.", -1);
            if (parts.length != 3 || parts[0].isBlank() || parts[1].isBlank()) {
                throw new InvalidJwtException();
            }
            String unsigned = parts[0] + "." + parts[1];
            byte[] suppliedSignature = DECODER.decode(parts[2]);
            if (!MessageDigest.isEqual(sign(unsigned), suppliedSignature)) {
                throw new InvalidJwtException();
            }

            JsonNode header = objectMapper.readTree(DECODER.decode(parts[0]));
            JsonNode claims = objectMapper.readTree(DECODER.decode(parts[1]));
            long now = Instant.now().getEpochSecond();
            if (!"HS256".equals(header.path("alg").asText())
                    || !"JWT".equals(header.path("typ").asText())
                    || !issuer.equals(claims.path("iss").asText())
                    || !claims.path("sub").isTextual()
                    || !claims.path("iat").canConvertToLong()
                    || !claims.path("exp").canConvertToLong()
                    || claims.path("iat").asLong() > now
                    || claims.path("exp").asLong() <= now
                    || claims.path("exp").asLong() <= claims.path("iat").asLong()
                    || claims.path("exp").asLong() - claims.path("iat").asLong() > 900
                    || !isStringArray(claims.path("roles"))
                    || !isStringArray(claims.path("permissions"))) {
                throw new InvalidJwtException();
            }
            return new AuthPrincipal(
                    claims.path("sub").asText(),
                    stringValues(claims.path("roles")),
                    stringValues(claims.path("permissions")));
        } catch (InvalidJwtException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new InvalidJwtException();
        }
    }

    public long ttlSeconds() {
        return ttlSeconds;
    }

    private String encodeJson(Object value) throws Exception {
        return ENCODER.encodeToString(objectMapper.writeValueAsBytes(value));
    }

    private byte[] sign(String value) throws GeneralSecurityException {
        Mac mac = Mac.getInstance(HMAC_ALGORITHM);
        mac.init(new SecretKeySpec(secret, HMAC_ALGORITHM));
        return mac.doFinal(value.getBytes(StandardCharsets.US_ASCII));
    }

    private static boolean isStringArray(JsonNode node) {
        if (!node.isArray()) {
            return false;
        }
        for (JsonNode value : node) {
            if (!value.isTextual()) {
                return false;
            }
        }
        return true;
    }

    private static List<String> stringValues(JsonNode node) {
        java.util.ArrayList<String> values = new java.util.ArrayList<>();
        node.forEach(value -> values.add(value.asText()));
        return List.copyOf(values);
    }

    public static final class InvalidJwtException extends RuntimeException {
        private InvalidJwtException() {
            super("Invalid access token");
        }
    }
}
