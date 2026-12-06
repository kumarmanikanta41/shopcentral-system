package com.shopcentral.auth.service;

import com.shopcentral.auth.api.AuthRequests;
import com.shopcentral.auth.api.AuthAdminRequests;
import com.shopcentral.auth.api.AuthAdminResponses;
import com.shopcentral.auth.api.AuthResponses;
import com.shopcentral.auth.security.AuthPrincipal;
import com.shopcentral.auth.security.JwtService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.PreparedStatement;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class AuthService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final int refreshTtlDays;
    private final int maxFailedLogins;
    private final int lockMinutes;

    public AuthService(
            JdbcTemplate jdbc,
            TransactionTemplate transactions,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            @Value("${security.refresh-token-ttl-days:30}") int refreshTtlDays,
            @Value("${security.login.max-failed-attempts:5}") int maxFailedLogins,
            @Value("${security.login.lock-duration-minutes:15}") int lockMinutes) {
        this.jdbc = jdbc;
        this.transactions = transactions;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.refreshTtlDays = refreshTtlDays;
        if (refreshTtlDays < 1 || refreshTtlDays > 90) {
            throw new IllegalStateException("Refresh-token TTL must be between 1 and 90 days");
        }
        if (maxFailedLogins < 1 || maxFailedLogins > 20 || lockMinutes < 1 || lockMinutes > 1440) {
            throw new IllegalStateException("Login lockout settings are outside allowed bounds");
        }
        this.maxFailedLogins = maxFailedLogins;
        this.lockMinutes = lockMinutes;
    }

    public AuthResponses.Token register(AuthRequests.Credentials request) {
        validatePassword(request.password());
        String email = request.email().trim();
        String normalizedEmail = normalizeEmail(email);
        try {
            return transactions.execute(status -> {
                long userId = insertUser(email, normalizedEmail, passwordEncoder.encode(request.password()));
                Long userRoleId = jdbc.queryForObject(
                        "SELECT id FROM roles WHERE role_code = 'ROLE_USER' AND is_assignable = TRUE",
                        Long.class);
                jdbc.update("INSERT INTO user_roles (user_id, role_id) VALUES (?, ?)", userId, userRoleId);
                jdbc.update("""
                        INSERT INTO user_role_audit
                            (subject_user_id, actor_user_id, role_id, event_action, reason)
                        VALUES (?, NULL, ?, 'GRANTED', 'Public customer registration')
                        """, userId, userRoleId);
                return createTokenResponse(userId, email);
            });
        } catch (DuplicateKeyException exception) {
            throw new AuthException(HttpStatus.CONFLICT, "email_in_use", "An account with this email already exists");
        }
    }

    public AuthResponses.Token login(AuthRequests.Credentials request) {
        String normalizedEmail = normalizeEmail(request.email());
        AuthResponses.Token response = transactions.execute(status -> {
            List<LoginUser> users = jdbc.query("""
                    SELECT id, password_hash, account_status, locked_until, failed_login_attempts
                    FROM users WHERE email_normalized = ? FOR UPDATE
                    """, (rs, row) -> new LoginUser(
                    rs.getLong("id"),
                    rs.getString("password_hash"),
                    rs.getString("account_status"),
                    rs.getTimestamp("locked_until"),
                    rs.getInt("failed_login_attempts")), normalizedEmail);
            if (users.isEmpty()) {
                return null;
            }

            LoginUser user = users.getFirst();
            Instant now = Instant.now();
            if (!"ACTIVE".equals(user.accountStatus())
                    || (user.lockedUntil() != null && user.lockedUntil().toInstant().isAfter(now))) {
                return null;
            }
            if (!passwordEncoder.matches(request.password(), user.passwordHash())) {
                recordFailedLogin(user.id(), user.failedLoginAttempts(), now);
                return null;
            }
            jdbc.update("""
                    UPDATE users
                    SET failed_login_attempts = 0, locked_until = NULL,
                        last_login_at = ?, updated_at = ?
                    WHERE id = ?
                    """, Timestamp.from(now), Timestamp.from(now), user.id());
            String email = jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, user.id());
            return createTokenResponse(user.id(), email);
        });
        if (response == null) {
            throw invalidCredentials();
        }
        return response;
    }

    public AuthResponses.Token refresh(String rawRefreshToken) {
        String tokenHash = hashRefreshToken(rawRefreshToken);
        AuthResponses.Token response = transactions.execute(status -> {
            List<RefreshRow> rows = jdbc.query("""
                    SELECT id, user_id, expires_at, revoked_at
                    FROM refresh_tokens WHERE token_hash = ? FOR UPDATE
                    """, (rs, row) -> new RefreshRow(
                    rs.getLong("id"),
                    rs.getLong("user_id"),
                    rs.getTimestamp("expires_at").toInstant(),
                    rs.getTimestamp("revoked_at")), hexToBytes(tokenHash));
            if (rows.isEmpty()) {
                throw invalidRefreshToken();
            }
            RefreshRow token = rows.getFirst();
            Instant now = Instant.now();
            if (token.revokedAt() != null) {
                revokeAllRefreshTokens(token.userId(), now);
                return null;
            }
            if (!token.expiresAt().isAfter(now)) {
                jdbc.update("UPDATE refresh_tokens SET revoked_at = ? WHERE id = ? AND revoked_at IS NULL",
                        Timestamp.from(now), token.id());
                return null;
            }
            requireActiveUser(token.userId());
            jdbc.update("UPDATE refresh_tokens SET revoked_at = ? WHERE id = ?",
                    Timestamp.from(now), token.id());
            AuthResponses.Token rotatedResponse = createTokenResponse(token.userId(),
                    jdbc.queryForObject("SELECT email FROM users WHERE id = ?", String.class, token.userId()));
            Long replacementId = jdbc.queryForObject(
                    "SELECT id FROM refresh_tokens WHERE token_hash = ?", Long.class,
                    hexToBytes(hashRefreshToken(rotatedResponse.refreshToken())));
            jdbc.update("UPDATE refresh_tokens SET replaced_by_token_id = ? WHERE id = ?", replacementId, token.id());
            return rotatedResponse;
        });
        if (response == null) {
            throw invalidRefreshToken();
        }
        return response;
    }

    public void logout(String rawRefreshToken, String subject) {
        long userId = parseSubject(subject);
        jdbc.update("""
                UPDATE refresh_tokens
                SET revoked_at = ?
                WHERE token_hash = ? AND user_id = ? AND revoked_at IS NULL
                """, Timestamp.from(Instant.now()), hexToBytes(hashRefreshToken(rawRefreshToken)), userId);
    }

    public AuthResponses.Me me(AuthPrincipal principal) {
        long userId = parseSubject(principal.subject());
        List<UserProfile> users = jdbc.query("""
                SELECT id, email, account_status FROM users WHERE id = ?
                """, (rs, row) -> new UserProfile(
                rs.getLong("id"), rs.getString("email"), rs.getString("account_status")), userId);
        if (users.isEmpty() || !"ACTIVE".equals(users.getFirst().accountStatus())) {
            throw new AuthException(HttpStatus.UNAUTHORIZED, "account_unavailable", "Account is unavailable");
        }
        UserProfile user = users.getFirst();
        return new AuthResponses.Me(
                user.id(), user.email(), user.accountStatus(), principal.roles(), principal.permissions());
    }

    public AuthAdminResponses.UserPage searchUsers(String emailPrefix, String status, int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new AuthException(HttpStatus.BAD_REQUEST, "invalid_pagination", "Pagination values are invalid");
        }
        int offset;
        try {
            offset = Math.multiplyExact(page, size);
        } catch (ArithmeticException exception) {
            throw new AuthException(HttpStatus.BAD_REQUEST, "invalid_pagination", "Pagination values are invalid");
        }
        String normalizedPrefix = null;
        if (emailPrefix != null && !emailPrefix.isBlank()) {
            normalizedPrefix = normalizeEmail(emailPrefix);
            if (normalizedPrefix.length() > 254 || !normalizedPrefix.matches("[a-z0-9._+@-]+")) {
                throw new AuthException(HttpStatus.BAD_REQUEST, "invalid_search", "Email prefix is invalid");
            }
        }
        if (status != null && !List.of("PENDING_VERIFICATION", "ACTIVE", "LOCKED", "DISABLED").contains(status)) {
            throw new AuthException(HttpStatus.BAD_REQUEST, "invalid_status", "Account status filter is invalid");
        }

        Long total = jdbc.queryForObject("""
                SELECT COUNT(*) FROM users
                WHERE (? IS NULL OR account_status = ?)
                  AND (? IS NULL OR email_normalized LIKE CONCAT(?, '%'))
                """, Long.class, status, status, normalizedPrefix, normalizedPrefix);
        List<AuthAdminResponses.User> users = jdbc.query("""
                SELECT id, email, account_status, created_at
                FROM users
                WHERE (? IS NULL OR account_status = ?)
                  AND (? IS NULL OR email_normalized LIKE CONCAT(?, '%'))
                ORDER BY id
                LIMIT ? OFFSET ?
                """, (rs, row) -> new AuthAdminResponses.User(
                rs.getLong("id"), rs.getString("email"), rs.getString("account_status"),
                rs.getTimestamp("created_at").toInstant()),
                status, status, normalizedPrefix, normalizedPrefix, size, offset);
        return new AuthAdminResponses.UserPage(users, page, size, total == null ? 0 : total);
    }

    public AuthAdminResponses.User updateAccountStatus(
            long userId, String status, String reason, String actorSubject, String requestId) {
        long actorId = requirePositiveSubject(actorSubject);
        requireDifferentActor(userId, actorId);
        if (userId <= 0 || !List.of("ACTIVE", "DISABLED").contains(status)
                || reason == null || reason.isBlank() || reason.length() > 500) {
            throw new AuthException(HttpStatus.BAD_REQUEST, "invalid_account_update",
                    "Account status and audit reason are required");
        }
        String safeRequestId = validateRequestId(requestId);
        return transactions.execute(transaction -> {
            List<String> statuses = jdbc.query(
                    "SELECT account_status FROM users WHERE id = ? FOR UPDATE",
                    (rs, row) -> rs.getString(1), userId);
            if (statuses.isEmpty()) {
                throw notFoundAccount();
            }
            String previousStatus = statuses.getFirst();
            if ("PENDING_VERIFICATION".equals(previousStatus)) {
                throw new AuthException(HttpStatus.CONFLICT, "account_not_eligible",
                        "Unverified accounts cannot be activated or disabled through this endpoint");
            }
            if (!Objects.equals(previousStatus, status)) {
                Instant now = Instant.now();
                jdbc.update("""
                        UPDATE users
                        SET account_status = ?, failed_login_attempts = 0, locked_until = NULL, updated_at = ?
                        WHERE id = ?
                        """, status, Timestamp.from(now), userId);
                jdbc.update("""
                        INSERT INTO user_account_audit
                            (subject_user_id, actor_user_id, previous_status, new_status, reason, request_id)
                        VALUES (?, ?, ?, ?, ?, ?)
                        """, userId, actorId, previousStatus, status, reason.trim(), safeRequestId);
                if ("DISABLED".equals(status)) {
                    revokeAllRefreshTokens(userId, now);
                }
            }
            return findAdminUser(userId);
        });
    }

    public List<AuthAdminResponses.Role> listUserRoles(long userId) {
        if (userId <= 0) {
            throw new AuthException(HttpStatus.BAD_REQUEST, "invalid_user_id", "User ID must be positive");
        }
        List<AuthAdminResponses.Role> roles = jdbc.query("""
                SELECT r.role_code, r.description, r.is_assignable, ur.assigned_at, ur.expires_at
                FROM user_roles ur
                JOIN roles r ON r.id = ur.role_id
                WHERE ur.user_id = ?
                ORDER BY r.role_code
                """, (rs, row) -> new AuthAdminResponses.Role(
                rs.getString("role_code"), rs.getString("description"), rs.getBoolean("is_assignable"),
                rs.getTimestamp("assigned_at").toInstant(),
                rs.getTimestamp("expires_at") == null ? null : rs.getTimestamp("expires_at").toInstant()), userId);
        if (roles.isEmpty() && !userExists(userId)) {
            throw notFoundAccount();
        }
        return roles;
    }

    public AuthAdminResponses.Role assignRole(
            long userId, AuthAdminRequests.RoleGrant request, String actorSubject, String requestId) {
        long actorId = requirePositiveSubject(actorSubject);
        requireDifferentActor(userId, actorId);
        String roleCode = request.roleCode().trim();
        String reason = request.reason().trim();
        Instant now = Instant.now();
        if (userId <= 0 || reason.isBlank()
                || request.expiresAt() != null && !request.expiresAt().isAfter(now)
                || !"ROLE_USER".equals(roleCode) && (request.expiresAt() == null
                        || request.expiresAt().isAfter(now.plus(90, ChronoUnit.DAYS)))) {
            throw new AuthException(HttpStatus.BAD_REQUEST, "invalid_role_grant",
                    "Role grant must have a reason and a valid expiry; staff roles are limited to 90 days");
        }
        String safeRequestId = validateRequestId(requestId);
        return transactions.execute(transaction -> {
            List<String> accountStatuses = jdbc.query(
                    "SELECT account_status FROM users WHERE id = ? FOR UPDATE",
                    (rs, row) -> rs.getString(1), userId);
            if (accountStatuses.isEmpty()) {
                throw notFoundAccount();
            }
            if (!"ACTIVE".equals(accountStatuses.getFirst())) {
                throw new AuthException(HttpStatus.CONFLICT, "account_not_active",
                        "Roles can only be assigned to active accounts");
            }
            List<RoleRow> roleRows = jdbc.query("""
                    SELECT id, role_code, description, is_assignable
                    FROM roles WHERE role_code = ? FOR UPDATE
                    """, (rs, row) -> new RoleRow(rs.getLong("id"), rs.getString("role_code"),
                    rs.getString("description"), rs.getBoolean("is_assignable")), roleCode);
            if (roleRows.isEmpty()) {
                throw new AuthException(HttpStatus.NOT_FOUND, "role_not_found", "Role was not found");
            }
            RoleRow role = roleRows.getFirst();
            if (!role.assignable()) {
                throw new AuthException(HttpStatus.CONFLICT, "role_not_assignable",
                        "This role is not enabled for administrative assignment");
            }
            List<AssignmentRow> existing = jdbc.query("""
                    SELECT assigned_at, expires_at FROM user_roles
                    WHERE user_id = ? AND role_id = ? FOR UPDATE
                    """, (rs, row) -> new AssignmentRow(rs.getTimestamp("assigned_at"),
                    rs.getTimestamp("expires_at")), userId, role.id());
            if (!existing.isEmpty()) {
                Timestamp existingExpiry = existing.getFirst().expiresAt();
                if (existingExpiry == null || existingExpiry.toInstant().isAfter(now)) {
                    throw new AuthException(HttpStatus.CONFLICT, "role_already_assigned",
                            "The user already has this active role");
                }
                jdbc.update("""
                        UPDATE user_roles
                        SET assigned_by_user_id = ?, assigned_at = ?, expires_at = ?
                        WHERE user_id = ? AND role_id = ?
                        """, actorId, Timestamp.from(now), timestamp(request.expiresAt()), userId, role.id());
            } else {
                jdbc.update("""
                        INSERT INTO user_roles (user_id, role_id, assigned_by_user_id, assigned_at, expires_at)
                        VALUES (?, ?, ?, ?, ?)
                        """, userId, role.id(), actorId, Timestamp.from(now), timestamp(request.expiresAt()));
            }
            jdbc.update("""
                    INSERT INTO user_role_audit
                        (subject_user_id, actor_user_id, role_id, event_action, reason, request_id)
                    VALUES (?, ?, ?, 'GRANTED', ?, ?)
                    """, userId, actorId, role.id(), reason, safeRequestId);
            return roleAssignment(userId, role);
        });
    }

    public void revokeRole(
            long userId, String roleCode, String reason, String actorSubject, String requestId) {
        long actorId = requirePositiveSubject(actorSubject);
        requireDifferentActor(userId, actorId);
        if (userId <= 0 || roleCode == null || !roleCode.matches("ROLE_[A-Z0-9_]{1,35}")
                || reason == null || reason.isBlank() || reason.length() > 500) {
            throw new AuthException(HttpStatus.BAD_REQUEST, "invalid_role_revocation",
                    "Role code and audit reason are required");
        }
        String safeRequestId = validateRequestId(requestId);
        transactions.executeWithoutResult(transaction -> {
            List<Long> users = jdbc.query("SELECT id FROM users WHERE id = ? FOR UPDATE",
                    (rs, row) -> rs.getLong(1), userId);
            if (users.isEmpty()) {
                throw notFoundAccount();
            }
            List<Long> roleIds = jdbc.query(
                    "SELECT id FROM roles WHERE role_code = ? FOR UPDATE",
                    (rs, row) -> rs.getLong(1), roleCode);
            if (roleIds.isEmpty()) {
                throw new AuthException(HttpStatus.NOT_FOUND, "role_not_found", "Role was not found");
            }
            long roleId = roleIds.getFirst();
            List<Long> assignments = jdbc.query("""
                    SELECT role_id FROM user_roles WHERE user_id = ? AND role_id = ? FOR UPDATE
                    """, (rs, row) -> rs.getLong(1), userId, roleId);
            if (assignments.isEmpty()) {
                throw new AuthException(HttpStatus.NOT_FOUND, "role_assignment_not_found",
                        "Role assignment was not found");
            }
            Long remainingRoles = jdbc.queryForObject("""
                    SELECT COUNT(*) FROM user_roles
                    WHERE user_id = ? AND role_id <> ?
                      AND (expires_at IS NULL OR expires_at > ?)
                    """, Long.class, userId, roleId, Timestamp.from(Instant.now()));
            if (remainingRoles == null || remainingRoles == 0) {
                throw new AuthException(HttpStatus.CONFLICT, "last_role_assignment",
                        "The user's last active role cannot be revoked");
            }
            jdbc.update("DELETE FROM user_roles WHERE user_id = ? AND role_id = ?", userId, roleId);
            jdbc.update("""
                    INSERT INTO user_role_audit
                        (subject_user_id, actor_user_id, role_id, event_action, reason, request_id)
                    VALUES (?, ?, ?, 'REVOKED', ?, ?)
                    """, userId, actorId, roleId, reason.trim(), safeRequestId);
        });
    }

    private AuthAdminResponses.User findAdminUser(long userId) {
        List<AuthAdminResponses.User> users = jdbc.query("""
                SELECT id, email, account_status, created_at FROM users WHERE id = ?
                """, (rs, row) -> new AuthAdminResponses.User(
                rs.getLong("id"), rs.getString("email"), rs.getString("account_status"),
                rs.getTimestamp("created_at").toInstant()), userId);
        if (users.isEmpty()) {
            throw notFoundAccount();
        }
        return users.getFirst();
    }

    private AuthAdminResponses.Role roleAssignment(long userId, RoleRow role) {
        List<AuthAdminResponses.Role> assignments = jdbc.query("""
                SELECT assigned_at, expires_at FROM user_roles WHERE user_id = ? AND role_id = ?
                """, (rs, row) -> new AuthAdminResponses.Role(
                role.code(), role.description(), role.assignable(),
                rs.getTimestamp("assigned_at").toInstant(),
                rs.getTimestamp("expires_at") == null ? null : rs.getTimestamp("expires_at").toInstant()),
                userId, role.id());
        if (assignments.isEmpty()) {
            throw new IllegalStateException("Role assignment was not persisted");
        }
        return assignments.getFirst();
    }

    private boolean userExists(long userId) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE id = ?", Integer.class, userId);
        return count != null && count > 0;
    }

    private static long requirePositiveSubject(String subject) {
        long userId = parseSubject(subject);
        if (userId <= 0) {
            throw new AuthException(HttpStatus.UNAUTHORIZED, "invalid_token", "Access token is invalid");
        }
        return userId;
    }

    private static void requireDifferentActor(long subjectUserId, long actorUserId) {
        if (subjectUserId == actorUserId) {
            throw new AuthException(HttpStatus.FORBIDDEN, "self_administration_denied",
                    "Administrative changes to your own account are not allowed");
        }
    }

    private static AuthException notFoundAccount() {
        return new AuthException(HttpStatus.NOT_FOUND, "account_not_found", "Account was not found");
    }

    private static Timestamp timestamp(Instant value) {
        return value == null ? null : Timestamp.from(value);
    }

    private static String validateRequestId(String requestId) {
        if (requestId == null || requestId.isBlank()) {
            return null;
        }
        if (!requestId.matches("[A-Za-z0-9._:-]{1,64}")) {
            throw new AuthException(HttpStatus.BAD_REQUEST, "invalid_request_id", "X-Request-ID is invalid");
        }
        return requestId;
    }

    private long insertUser(String email, String normalizedEmail, String passwordHash) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement("""
                    INSERT INTO users
                        (email, email_normalized, password_hash, account_status)
                    VALUES (?, ?, ?, 'ACTIVE')
                    """, new String[]{"id"});
            statement.setString(1, email);
            statement.setString(2, normalizedEmail);
            statement.setString(3, passwordHash);
            return statement;
        }, keyHolder);
        Number key = keyHolder.getKey();
        if (key == null) {
            throw new IllegalStateException("Database did not return the new user id");
        }
        return key.longValue();
    }

    private AuthResponses.Token createTokenResponse(long userId, String email) {
        requireActiveUser(userId);
        List<String> roles = jdbc.query("""
                SELECT DISTINCT r.role_code
                FROM user_roles ur
                JOIN roles r ON r.id = ur.role_id
                WHERE ur.user_id = ?
                  AND (ur.expires_at IS NULL OR ur.expires_at > ?)
                ORDER BY r.role_code
                """, (rs, row) -> rs.getString(1), userId, Timestamp.from(Instant.now()));
        List<String> permissions = jdbc.query("""
                SELECT DISTINCT p.permission_code
                FROM user_roles ur
                JOIN roles r ON r.id = ur.role_id
                JOIN role_permissions rp ON rp.role_id = r.id
                JOIN permissions p ON p.id = rp.permission_id
                WHERE ur.user_id = ?
                  AND (ur.expires_at IS NULL OR ur.expires_at > ?)
                ORDER BY p.permission_code
                """, (rs, row) -> rs.getString(1), userId, Timestamp.from(Instant.now()));
        if (roles.isEmpty()) {
            throw new AuthException(HttpStatus.UNAUTHORIZED, "account_unavailable", "Account has no active role");
        }

        String accessToken = jwtService.issue(Long.toString(userId), roles, permissions);
        String refreshToken = generateRefreshToken();
        Instant expiresAt = Instant.now().plus(refreshTtlDays, ChronoUnit.DAYS);
        jdbc.update("""
                INSERT INTO refresh_tokens (user_id, token_hash, expires_at)
                VALUES (?, ?, ?)
                """, userId, hexToBytes(hashRefreshToken(refreshToken)), Timestamp.from(expiresAt));
        return new AuthResponses.Token(
                userId, email, accessToken, "Bearer", jwtService.ttlSeconds(),
                refreshToken, roles, permissions);
    }

    private void requireActiveUser(long userId) {
        List<String> statuses = jdbc.query(
                "SELECT account_status FROM users WHERE id = ?",
                (rs, row) -> rs.getString(1), userId);
        if (statuses.isEmpty() || !"ACTIVE".equals(statuses.getFirst())) {
            throw new AuthException(HttpStatus.UNAUTHORIZED, "account_unavailable", "Account is unavailable");
        }
    }

    private void recordFailedLogin(long userId, int failures, Instant now) {
        if (failures + 1 >= maxFailedLogins) {
            jdbc.update("""
                    UPDATE users SET failed_login_attempts = ?, locked_until = ?, updated_at = ?
                    WHERE id = ?
                    """, maxFailedLogins, Timestamp.from(now.plus(lockMinutes, ChronoUnit.MINUTES)),
                    Timestamp.from(now), userId);
        } else {
            jdbc.update("""
                    UPDATE users SET failed_login_attempts = ?, updated_at = ? WHERE id = ?
                    """, failures + 1, Timestamp.from(now), userId);
        }
    }

    private void revokeAllRefreshTokens(long userId, Instant now) {
        jdbc.update("""
                UPDATE refresh_tokens SET revoked_at = ?
                WHERE user_id = ? AND revoked_at IS NULL
                """, Timestamp.from(now), userId);
    }

    private static void validatePassword(String password) {
        long characterGroups = List.of(
                password.matches(".*[a-z].*"),
                password.matches(".*[A-Z].*"),
                password.matches(".*[0-9].*"),
                password.matches(".*[^A-Za-z0-9].*")
        ).stream().filter(Boolean::booleanValue).count();
        if (password.getBytes(StandardCharsets.UTF_8).length > 72 || characterGroups < 3) {
            throw new AuthException(HttpStatus.BAD_REQUEST, "weak_password",
                    "Password must contain at least three of lowercase, uppercase, number, and symbol and fit BCrypt's 72-byte limit");
        }
    }

    private static AuthException invalidCredentials() {
        return new AuthException(HttpStatus.UNAUTHORIZED, "invalid_credentials", "Email or password is incorrect");
    }

    private static AuthException invalidRefreshToken() {
        return new AuthException(HttpStatus.UNAUTHORIZED, "invalid_refresh_token", "Refresh token is invalid or expired");
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private static long parseSubject(String subject) {
        try {
            return Long.parseLong(subject);
        } catch (NumberFormatException exception) {
            throw new AuthException(HttpStatus.UNAUTHORIZED, "invalid_token", "Access token is invalid");
        }
    }

    private static String generateRefreshToken() {
        byte[] random = new byte[32];
        SECURE_RANDOM.nextBytes(random);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(random);
    }

    private static String hashRefreshToken(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(digest);
        } catch (Exception exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private static byte[] hexToBytes(String hex) {
        return java.util.HexFormat.of().parseHex(hex);
    }

    private record LoginUser(
            long id, String passwordHash, String accountStatus, Timestamp lockedUntil, int failedLoginAttempts) {
    }

    private record RefreshRow(long id, long userId, Instant expiresAt, Timestamp revokedAt) {
    }

    private record UserProfile(long id, String email, String accountStatus) {
    }

    private record RoleRow(long id, String code, String description, boolean assignable) {
    }

    private record AssignmentRow(Timestamp assignedAt, Timestamp expiresAt) {
    }
}
