# ShopCentral API Gateway

Local-only Spring Cloud Gateway for routing requests to ShopCentral APIs. It listens on port `8080`, preserves the incoming path and query string, verifies supplied JWT bearer tokens, and leaves endpoint authorization to the service that owns each resource. Requests without a token are passed through so public auth/catalog routes continue to work; protected services must reject unauthenticated calls themselves.

## Routes

| Gateway path | Destination |
|---|---|
| `/api/v1/auth/**` | `http://localhost:8081` |
| `/api/v1/users/**` | `http://localhost:8082` |
| `/api/v1/products/**`, `/api/v1/inventory/**` | `http://localhost:8083` |
| `/api/v1/cart/**` | `http://localhost:8084` |
| `/api/v1/orders/**` | `http://localhost:8085` |
| `/api/v1/admin/orders/**` | `http://localhost:8085` |
| `/api/v1/admin/users/**` | `http://localhost:8081` |
| `/api/v1/payments/**`, `/api/v1/webhooks/**` | `http://localhost:8086` |

Routes preserve the `/api/v1` prefix so they match the service controller mappings. Direct local service URLs remain available for service development.

## Run locally

Prerequisites: Java 25, Maven 3.9+, and the relevant service running on its local port.

All services that issue or validate access tokens must share the same local HS256 signing key and issuer. Supply a Base64-encoded random secret of at least 32 bytes; never commit it:

```powershell
$secretBytes = New-Object byte[] 32
$rng = [Security.Cryptography.RandomNumberGenerator]::Create()
$rng.GetBytes($secretBytes)
$env:JWT_SECRET = [Convert]::ToBase64String($secretBytes)
$rng.Dispose()
$env:SHOPCENTRAL_JWT_ISSUER = "shopcentral-auth"
mvn spring-boot:run
```

The gateway accepts only HS256, validates issuer and standard JWT time claims, and rejects malformed/invalid supplied bearer tokens. It does not make role or permission decisions. Configure the auth service and every resource service with the same `JWT_SECRET` string and issuer. The default issuer is `shopcentral-auth`; override it consistently if the services use another local issuer.

`JWT_SECRET` is required at startup. Only the `local` profile is provided; this module has no Docker or database dependency and does not provide production profile configuration.

## Local safeguards and health

- CORS allows only `http://localhost:5173` and `http://localhost:3000`, with explicit methods/headers and credentials.
- Every request gets a validated/preserved or generated `X-Request-ID`, forwarded upstream and returned to the caller.
- Request bodies are capped at 1 MiB, upstream connection timeout is 2 seconds, response timeout is 5 seconds, and the outbound connection pool is bounded.
- Health endpoints: `http://localhost:8080/actuator/health`, `/actuator/health/liveness`, and `/actuator/health/readiness`.

The gateway does not aggregate Swagger. Use service-owned local OpenAPI pages directly:

| Service | OpenAPI | Swagger UI |
|---|---|---|
| Auth | `http://localhost:8081/v3/api-docs` | `http://localhost:8081/swagger-ui/index.html` |
| User | `http://localhost:8082/v3/api-docs` | `http://localhost:8082/swagger-ui/index.html` |
| Product/inventory | `http://localhost:8083/v3/api-docs` | `http://localhost:8083/swagger-ui/index.html` |
| Cart | `http://localhost:8084/v3/api-docs` | `http://localhost:8084/swagger-ui/index.html` |
| Order | `http://localhost:8085/v3/api-docs` | `http://localhost:8085/swagger-ui/index.html` |
| Payment | `http://localhost:8086/v3/api-docs` | `http://localhost:8086/swagger-ui/index.html` |

## Verify

```powershell
mvn test
mvn package
```
