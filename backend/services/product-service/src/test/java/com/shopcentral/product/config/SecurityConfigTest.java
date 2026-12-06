package com.shopcentral.product.config;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;

class SecurityConfigTest {
    private static final String SECRET = "a-test-secret-that-is-at-least-thirty-two-bytes";

    @Test
    void hs256DecoderRequiresIssuerAndRequiredClaims() {
        JwtDecoder decoder = new SecurityConfig().jwtDecoder(SECRET);
        Jwt valid = signedToken(Map.of("iss", "shopcentral-auth", "sub", "operator-1",
                "roles", List.of("ROLE_ADMIN"), "permissions", List.of("catalog.manage")));
        assertEquals("operator-1", decoder.decode(valid.getTokenValue()).getSubject());

        Jwt wrongIssuer = signedToken(Map.of("iss", "other-issuer", "sub", "operator-1",
                "roles", List.of("ROLE_ADMIN"), "permissions", List.of("catalog.manage")));
        assertThrows(JwtException.class, () -> decoder.decode(wrongIssuer.getTokenValue()));

        Jwt missingPermissions = signedToken(Map.of("iss", "shopcentral-auth", "sub", "operator-1",
                "roles", List.of("ROLE_ADMIN")));
        assertThrows(JwtException.class, () -> decoder.decode(missingPermissions.getTokenValue()));
    }

    @Test
    void rejectsMissingOrShortSigningSecret() {
        assertThrows(IllegalStateException.class, () -> new SecurityConfig().jwtDecoder(""));
        assertThrows(IllegalStateException.class, () -> new SecurityConfig().jwtDecoder("short"));
    }

    private static Jwt signedToken(Map<String, Object> claims) {
        var key = new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        var encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
        Instant now = Instant.now();
        return encoder.encode(JwtEncoderParameters.from(
                        JwsHeader.with(MacAlgorithm.HS256).build(),
                        JwtClaimsSet.builder().issuer((String) claims.get("iss"))
                                .subject((String) claims.get("sub"))
                                .issuedAt(now).expiresAt(now.plusSeconds(60))
                                .claims(values -> values.putAll(claims)).build()));
    }
}
