package com.shopcentral.auth;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthApiTests {

    private static final String REGISTER_JSON =
            "{\"email\":\"customer@example.com\",\"password\":\"Good-Passw0rd!\"}";

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ObjectMapper objectMapper;

    @BeforeEach
    void cleanDatabase() {
        jdbc.update("DELETE FROM refresh_tokens");
        jdbc.update("DELETE FROM user_account_audit");
        jdbc.update("DELETE FROM user_roles");
        jdbc.update("DELETE FROM user_role_audit");
        jdbc.update("DELETE FROM users");
    }

    @Test
    void registrationAssignsOnlyUserRoleAndRejectsRoleOrStatusFields() throws Exception {
        mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(REGISTER_JSON))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.roles", contains("ROLE_USER")))
                .andExpect(jsonPath("$.permissions", hasSize(2)));

        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM user_role_audit WHERE event_action = 'GRANTED' AND actor_user_id IS NULL",
                Integer.class)).isEqualTo(1);
        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM user_roles ur JOIN roles r ON r.id = ur.role_id WHERE r.role_code <> 'ROLE_USER'",
                Integer.class)).isZero();

        mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"admin@example.com\",\"password\":\"Good-Passw0rd!\","
                                + "\"roles\":[\"ROLE_ADMIN\"],\"accountStatus\":\"ACTIVE\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid_request"));
    }

    @Test
    void loginMeRefreshRotationAndReuseRevocationWork() throws Exception {
        register();
        MvcResult login = mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(REGISTER_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles", contains("ROLE_USER")))
                .andReturn();
        JsonNode loginBody = objectMapper.readTree(login.getResponse().getContentAsString());
        String accessToken = loginBody.path("accessToken").asText();
        String firstRefresh = loginBody.path("refreshToken").asText();

        mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("customer@example.com"))
                .andExpect(jsonPath("$.permissions", hasSize(2)));

        MvcResult refresh = mvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + firstRefresh + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String secondRefresh = objectMapper.readTree(refresh.getResponse().getContentAsString())
                .path("refreshToken").asText();
        org.assertj.core.api.Assertions.assertThat(secondRefresh).isNotEqualTo(firstRefresh);

        mvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + firstRefresh + "\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("invalid_refresh_token"));
        mvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + secondRefresh + "\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void logoutRequiresAuthenticationAndRevokesTheProvidedSession() throws Exception {
        MvcResult registered = register();
        JsonNode registration = objectMapper.readTree(registered.getResponse().getContentAsString());
        String accessToken = registration.path("accessToken").asText();
        String refreshToken = registration.path("refreshToken").asText();

        mvc.perform(post("/api/v1/auth/logout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + refreshToken + "\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("authentication_required"));

        mvc.perform(post("/api/v1/auth/logout")
                        .header("Authorization", "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + refreshToken + "\"}"))
                .andExpect(status().isNoContent());
        mvc.perform(post("/api/v1/auth/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + refreshToken + "\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void protectedEndpointsAndInvalidPasswordsReturnConsistentErrors() throws Exception {
        mvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.path").value("/api/v1/auth/me"));

        mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"weak@example.com\",\"password\":\"passwordpassword\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("weak_password"));

        mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"not-an-email\",\"password\":\"Good-Passw0rd!\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_failed"));
    }

    @Test
    void repeatedFailedLoginsTemporarilyLockTheAccount() throws Exception {
        register();
        String invalidPassword = "{\"email\":\"customer@example.com\",\"password\":\"Wrong-Passw0rd!\"}";
        for (int attempt = 0; attempt < 5; attempt++) {
            mvc.perform(post("/api/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(invalidPassword))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("invalid_credentials"));
        }
        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject(
                "SELECT failed_login_attempts FROM users WHERE email_normalized = ?",
                Integer.class, "customer@example.com")).isEqualTo(5);
        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject(
                "SELECT locked_until IS NOT NULL FROM users WHERE email_normalized = ?",
                Boolean.class, "customer@example.com")).isTrue();
        mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(REGISTER_JSON))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void healthAndOpenApiEndpointsArePublic() throws Exception {
        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title").value("ShopCentral Auth API"));
    }

    @Test
    void unmappedRoutesUseTheStandardApiErrorShape() throws Exception {
        JsonNode registered = objectMapper.readTree(register().getResponse().getContentAsString());
        mvc.perform(get("/route-that-does-not-exist")
                        .header("Authorization", "Bearer " + registered.path("accessToken").asText()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("not_found"))
                .andExpect(jsonPath("$.path").value("/route-that-does-not-exist"));
    }

    @Test
    void alteredJwtSignatureIsRejected() throws Exception {
        JsonNode registered = objectMapper.readTree(register().getResponse().getContentAsString());
        String[] parts = registered.path("accessToken").asText().split("\\.");
        char replacement = parts[2].charAt(0) == 'A' ? 'B' : 'A';
        parts[2] = replacement + parts[2].substring(1);
        String alteredToken = String.join(".", parts);
        mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + alteredToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("invalid_token"));
    }

    @Test
    void customerAdminCanSearchAndDisableAccountsWithRefreshRevocation() throws Exception {
        JsonNode target = objectMapper.readTree(register("target@example.com")
                .getResponse().getContentAsString());
        long targetId = target.path("userId").asLong();
        String targetRefreshToken = target.path("refreshToken").asText();

        JsonNode admin = objectMapper.readTree(register("admin@example.com")
                .getResponse().getContentAsString());
        long adminId = admin.path("userId").asLong();
        jdbc.update("DELETE FROM user_roles WHERE user_id = ?", adminId);
        jdbc.update("INSERT INTO user_roles (user_id, role_id) VALUES (?, 2)", adminId);
        JsonNode adminLogin = objectMapper.readTree(login("admin@example.com")
                .getResponse().getContentAsString());
        String adminToken = adminLogin.path("accessToken").asText();

        mvc.perform(get("/api/v1/admin/users")
                        .param("emailPrefix", "target@")
                        .param("status", "ACTIVE")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.users[0].userId").value(targetId));

        mvc.perform(patch("/api/v1/admin/users/{userId}/status", targetId)
                        .header("Authorization", "Bearer " + adminToken)
                        .header("X-Request-ID", "account-disable-test")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DISABLED\",\"reason\":\"Support requested closure\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountStatus").value("DISABLED"));
        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM user_account_audit
                WHERE subject_user_id = ? AND actor_user_id = ? AND request_id = ?
                """, Integer.class, targetId, adminId, "account-disable-test")).isEqualTo(1);
        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject("""
                SELECT revoked_at IS NOT NULL FROM refresh_tokens
                WHERE user_id = ? AND token_hash = ?
                """, Boolean.class, targetId, java.util.HexFormat.of().parseHex(
                hashRefreshToken(targetRefreshToken)))).isTrue();
        mvc.perform(get("/api/v1/admin/users")
                        .header("Authorization", "Bearer " + target.path("accessToken").asText()))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"target@example.com\",\"password\":\"Good-Passw0rd!\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void accessAdminCanAssignAndRevokeEligibleRolesButCannotRemoveTheLastRole() throws Exception {
        JsonNode target = objectMapper.readTree(register("target@example.com")
                .getResponse().getContentAsString());
        long targetId = target.path("userId").asLong();
        JsonNode accessAdmin = objectMapper.readTree(register("access-admin@example.com")
                .getResponse().getContentAsString());
        long adminId = accessAdmin.path("userId").asLong();
        jdbc.update("DELETE FROM user_roles WHERE user_id = ?", adminId);
        jdbc.update("INSERT INTO user_roles (user_id, role_id) VALUES (?, 4)", adminId);
        JsonNode accessAdminLogin = objectMapper.readTree(login("access-admin@example.com")
                .getResponse().getContentAsString());
        String accessAdminToken = accessAdminLogin.path("accessToken").asText();
        String expiry = java.time.Instant.now().plusSeconds(30L * 24 * 60 * 60).toString();

        mvc.perform(post("/api/v1/admin/users/{userId}/roles", targetId)
                        .header("Authorization", "Bearer " + accessAdminToken)
                        .header("X-Request-ID", "role-grant-test")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roleCode\":\"ROLE_ADMIN\",\"expiresAt\":\"" + expiry
                                + "\",\"reason\":\"Temporary operations coverage\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roleCode").value("ROLE_ADMIN"))
                .andExpect(jsonPath("$.assignable").value(true));

        mvc.perform(post("/api/v1/admin/users/{userId}/roles", targetId)
                        .header("Authorization", "Bearer " + accessAdminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roleCode\":\"ROLE_SUPPORT\",\"expiresAt\":\"" + expiry
                                + "\",\"reason\":\"Unsupported specialist role\"}"))
                .andExpect(status().isConflict());
        mvc.perform(delete("/api/v1/admin/users/{userId}/roles/ROLE_SUPPORT", targetId)
                        .param("reason", "No assignment exists")
                        .header("Authorization", "Bearer " + accessAdminToken))
                .andExpect(status().isNotFound());

        mvc.perform(delete("/api/v1/admin/users/{userId}/roles/ROLE_USER", targetId)
                        .param("reason", "Customer account converted to staff")
                        .header("Authorization", "Bearer " + accessAdminToken))
                .andExpect(status().isNoContent());
        mvc.perform(delete("/api/v1/admin/users/{userId}/roles/ROLE_ADMIN", targetId)
                        .param("reason", "Must retain an active role")
                        .header("Authorization", "Bearer " + accessAdminToken))
                .andExpect(status().isConflict());
        mvc.perform(get("/api/v1/admin/users/{userId}/roles", targetId)
                        .header("Authorization", "Bearer " + accessAdminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].roleCode").value("ROLE_ADMIN"));
        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM user_role_audit
                WHERE subject_user_id = ? AND actor_user_id = ? AND request_id = ?
                """, Integer.class, targetId, adminId, "role-grant-test")).isEqualTo(1);
    }

    private MvcResult register() throws Exception {
        return register("customer@example.com");
    }

    private MvcResult register(String email) throws Exception {
        return mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"Good-Passw0rd!\"}"))
                .andExpect(status().isCreated())
                .andReturn();
    }

    private MvcResult login(String email) throws Exception {
        return mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"Good-Passw0rd!\"}"))
                .andExpect(status().isOk())
                .andReturn();
    }

    private static String hashRefreshToken(String refreshToken) throws Exception {
        byte[] digest = java.security.MessageDigest.getInstance("SHA-256")
                .digest(refreshToken.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        return java.util.HexFormat.of().formatHex(digest);
    }
}
