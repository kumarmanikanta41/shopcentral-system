# ShopCentral User Service

Spring Boot 4.2 / Java 25 service for customer profiles and addresses. The service accesses only
`shopcentral_user_schema` (`user_profiles` and `user_addresses`); it does not read authentication
tables or accept a caller-supplied owner ID.

## API

All self-service paths require a signed access token issued with issuer `shopcentral-auth`. The
numeric JWT `sub` is the profile `user_id`. The token must contain string-list `roles` and
`permissions` claims; authorization is by stable permission code, not by role name.

| Method and path | Permission | Purpose |
|---|---|---|
| `GET /api/v1/users/me` | `profile.read.own` | Read profile |
| `PUT /api/v1/users/me` | `profile.manage.own` | Replace editable profile fields |
| `GET /api/v1/users/me/addresses` | `addresses.manage.own` | List addresses |
| `GET /api/v1/users/me/addresses/{addressId}` | `addresses.manage.own` | Read owned address |
| `POST /api/v1/users/me/addresses` | `addresses.manage.own` | Create address |
| `PUT /api/v1/users/me/addresses/{addressId}` | `addresses.manage.own` | Replace owned address |
| `DELETE /api/v1/users/me/addresses/{addressId}` | `addresses.manage.own` | Delete owned address |

Profile writes cannot change authentication email, password, roles, permissions, or account state.
The profile resource is initialized if it has not yet been created. Address ownership is included
in every database query; unknown and other users' address IDs both return 404. Marking an address
default atomically clears the existing default of the same type for that user.

Admin customer search/deactivation is intentionally not exposed: the search and account state
belong to `shopcentral_auth_schema`, and this service must not access another service's schema or
change its ownership.

## Configuration and run

`JWT_SECRET` is required and must contain at least 32 UTF-8 bytes. Configure the shared HS256
secret through the environment/secret manager; no signing key is committed or defaulted.

```powershell
$env:JWT_SECRET = '<at-least-32-byte-shared-secret>'
$env:DB_URL = 'jdbc:mysql://localhost:3306/shopcentral_user_schema?useSSL=false&allowPublicKeyRetrieval=true&connectionTimeZone=UTC'
$env:DB_USERNAME = 'root'
$env:DB_PASSWORD = '<local-mysql-password>'
$env:OPENAPI_ENABLED = 'true'
mvn spring-boot:run
```

Database defaults target host MySQL at `localhost:3306`; credentials are configurable through
`DB_USERNAME` and `DB_PASSWORD`. Supply passwords and JWT signing secrets only through the process
environment or a secret manager. OpenAPI is disabled by default and can be enabled locally with
`OPENAPI_ENABLED=true`. The runtime user should be restricted to the user schema.
The service does not run migrations or connect to a database as part of tests/builds.

## API docs and health

- Swagger UI: provided only by the authenticated, on-demand Swagger Service at `http://localhost:8090/swagger-ui/index.html`
- OpenAPI JSON: private service endpoint used by the Swagger Service; do not publish it through public ingress
- Health: `http://localhost:8082/actuator/health`

## Build and tests

Run from this directory:

```powershell
mvn test
mvn package
```
