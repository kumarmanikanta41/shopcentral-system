package com.shopcentral.userservice.api;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.shopcentral.userservice.api.dto.ProfileResponse;
import com.shopcentral.userservice.config.SecurityConfig;
import com.shopcentral.userservice.service.UserProfileService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = UserController.class, properties = "JWT_SECRET=test-only-key-with-more-than-32-bytes")
@org.springframework.context.annotation.Import(SecurityConfig.class)
class UserAuthorizationTest {
    private static final String TEST_SECRET = "test-only-key-with-more-than-32-bytes";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserProfileService service;

    @Autowired
    private Converter<Jwt, AbstractAuthenticationToken> jwtAuthenticationConverter;

    @Autowired
    private JwtDecoder jwtDecoder;

    @Test
    void acceptsOnlyExpectedIssuerAndRequiredJwtClaims() throws Exception {
        Jwt decoded = jwtDecoder.decode(signedToken("shopcentral-auth", "42", List.of("ROLE_USER"),
                List.of("profile.read.own")));
        org.junit.jupiter.api.Assertions.assertEquals("42", decoded.getSubject());

        org.junit.jupiter.api.Assertions.assertThrows(JwtException.class,
                () -> jwtDecoder.decode(signedToken("untrusted-issuer", "42", List.of("ROLE_USER"),
                        List.of("profile.read.own"))));
        org.junit.jupiter.api.Assertions.assertThrows(JwtException.class,
                () -> jwtDecoder.decode(signedToken("shopcentral-auth", "42", List.of("ROLE_USER"), null)));
    }

    @Test
    void convertsOnlyPermissionClaimsToAuthorities() {
        Jwt token = Jwt.withTokenValue("test")
                .header("alg", "HS256")
                .subject("42")
                .claim("roles", List.of("ROLE_ADMIN"))
                .claim("permissions", List.of("profile.read.own"))
                .build();

        var authentication = jwtAuthenticationConverter.convert(token);

        org.junit.jupiter.api.Assertions.assertNotNull(authentication);
        org.junit.jupiter.api.Assertions.assertEquals(
                List.of("profile.read.own"),
                authentication.getAuthorities().stream().map(authority -> authority.getAuthority()).toList());
    }

    @Test
    void requiresAuthenticationAndReturnsConsistentErrorShape() throws Exception {
        mockMvc.perform(get("/api/v1/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.path").value("/api/v1/users/me"));
    }

    @Test
    void roleAloneCannotGrantProfileAccess() throws Exception {
        mockMvc.perform(get("/api/v1/users/me")
                        .with(jwt().jwt(token -> token.subject("42"))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

        verifyNoInteractions(service);
    }

    @Test
    void passesJwtSubjectAsOwnerWhenPermissionIsPresent() throws Exception {
        when(service.getProfile(42L)).thenReturn(new ProfileResponse(
                42L, "Ada", "Lovelace", null, null,
                LocalDateTime.parse("2026-01-01T10:00:00"),
                LocalDateTime.parse("2026-01-02T10:00:00")));

        mockMvc.perform(get("/api/v1/users/me")
                        .accept(MediaType.APPLICATION_JSON)
                        .with(jwt().jwt(token -> token.subject("42"))
                                .authorities(new SimpleGrantedAuthority("profile.read.own"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(42));

        verify(service).getProfile(42L);
    }

    private static String signedToken(String issuer, String subject, List<String> roles,
                                      List<String> permissions) throws Exception {
        JWTClaimsSet.Builder claims = new JWTClaimsSet.Builder()
                .issuer(issuer)
                .subject(subject)
                .issueTime(Date.from(Instant.now()))
                .expirationTime(Date.from(Instant.now().plusSeconds(120)));
        if (roles != null) {
            claims.claim("roles", roles);
        }
        if (permissions != null) {
            claims.claim("permissions", permissions);
        }
        SignedJWT token = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims.build());
        token.sign(new MACSigner(TEST_SECRET.getBytes(StandardCharsets.UTF_8)));
        return token.serialize();
    }
}
