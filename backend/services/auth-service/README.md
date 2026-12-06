# ShopCentral Auth Service

Spring Boot 4.2 / Java 25 service for customer registration, login, refresh-token rotation, logout, identity, and audited account/role administration. It reads role and permission grants from `shopcentral_auth_schema`; public registration always assigns only the assignable `ROLE_USER`. Email verification and password-reset flows are not implemented.

## Run locally

The database must already exist and have the auth migrations from `backend/database-migration` applied. This service does not create schemas or run migrations.

In PowerShell, create a fresh local JWT key for this shell and start with the development profile:

```powershell
$bytes = New-Object byte[] 32
$rng = [Security.Cryptography.RandomNumberGenerator]::Create()
$rng.GetBytes($bytes)
$env:JWT_SECRET = [Convert]::ToBase64String($bytes)
$rng.Dispose()
$env:DB_USERNAME = "root"
$env:DB_PASSWORD = "<your-local-mysql-password>"
$env:OPENAPI_ENABLED = "true"
mvn spring-boot:run -Dspring-boot.run.profiles=dev
```

The service listens on port `8081`. The default JDBC URL is `jdbc:mysql://localhost:3306/shopcentral_auth_schema?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC`; set `DB_PASSWORD` through a local secret manager or environment configuration. Use the same `JWT_SECRET` value for the gateway and every resource service launched in this local session. API docs are disabled by default and are enabled for local testing with `OPENAPI_ENABLED=true`.

`JWT_SECRET` is required in every profile and must contain at least 32 UTF-8 bytes. Set it through a secret manager or environment configuration in deployed environments. Access tokens use HMAC-SHA256, issuer `shopcentral-auth`, and an expiration between 60 and 900 seconds (900 seconds by default). Refresh tokens are random, single-use, rotated, and stored as SHA-256 hashes.

Login lockout defaults to five failed attempts for 15 minutes; configure with `AUTH_MAX_FAILED_LOGINS` and `AUTH_LOCK_DURATION_MINUTES` (bounded to 1–20 attempts and 1–1,440 minutes).

## API

| Method | Path | Access | Purpose |
|---|---|---|---|
| `POST` | `/api/v1/auth/register` | Public | Create customer account and return tokens |
| `POST` | `/api/v1/auth/login` | Public | Authenticate and return tokens |
| `POST` | `/api/v1/auth/refresh` | Public | Rotate a refresh token |
| `POST` | `/api/v1/auth/logout` | Bearer JWT | Revoke this user's refresh token |
| `GET` | `/api/v1/auth/me` | Bearer JWT | Return current user and token authorization claims |
| `GET` | `/api/v1/admin/users` | `customers.read.limited` | Search accounts by bounded email prefix and status |
| `PATCH` | `/api/v1/admin/users/{userId}/status` | `customers.deactivate` | Activate/disable an account and write an audit record |
| `GET` | `/api/v1/admin/users/{userId}/roles` | `access.roles.assign` | List role assignments |
| `POST` | `/api/v1/admin/users/{userId}/roles` | `access.roles.assign` | Grant an assignable role with expiry/reason and audit |
| `DELETE` | `/api/v1/admin/users/{userId}/roles/{roleCode}` | `access.roles.assign` | Revoke a role with reason and audit |
| `GET` | `/actuator/health` | Public | Health status |

Swagger UI is provided only by the authenticated, on-demand Swagger Service at `http://localhost:8090/swagger-ui/index.html`. Keep this service's OpenAPI JSON endpoint on the private service network; the Auth Service does not host a Swagger UI.

Registration and login accept `email` and `password`. Refresh and logout accept `refreshToken`. Unknown fields (including caller-supplied role, status, or permissions) are rejected. API errors use a JSON object with `timestamp`, `status`, `error`, `code`, `message`, and `path`.

The JWT `roles` and `permissions` are loaded from `user_roles`, `roles`, `role_permissions`, and `permissions`. Role administration checks `is_assignable`, limits staff-role expiry to 90 days, prevents self-administration and protects the last active role. The local fixture can authenticate its specialist-role test accounts without making those roles assignable. Registration and session creation do not accept authorization claims from clients.

## Verify

```powershell
mvn test
```

Tests use an isolated in-memory H2 database and do not connect to MySQL. Run `mvn package` to build the executable Spring Boot artifact.
