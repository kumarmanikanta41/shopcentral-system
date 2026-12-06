# Run and Monitor ShopCentral Services in IntelliJ IDEA

This guide covers starting the backend modules individually from IntelliJ IDEA. It follows the current local setup: native MySQL, Config Server, Flyway migration job, API services, Gateway, and optional Swagger/Notification services.

> **Important status note:** The latest test report records passing automated tests, but says live service startup after Config Server client wiring remains unverified. A prior Config Server runtime attempt did not leave a listener on port `8888`. Follow the sequence below and verify each service's startup log and health endpoint before starting dependent services; do not treat test success as proof of live startup.

## 1. Prerequisites

- IntelliJ IDEA with Java support. IntelliJ IDEA Ultimate provides Spring Boot run configurations; with another edition, use ordinary **Application** configurations.
- JDK 25 configured in IntelliJ as the Project SDK and Maven importer/runner JDK.
- Maven 3.9 or later.
- The host's local MySQL running at `localhost:3306`, with credentials for the local development setup.
- Local environment variables configured for the Config Server and service clients (see [Section 4](#4-configure-local-environment-variables)).
- Optional: Kafka listening on `localhost:9092` only if you intend to run Notification and test event delivery.

The default setup uses **native MySQL on port 3306**. The optional [Compose file](../../backend/local/compose.yaml) maps its MySQL container to host port `3307`; it is not the documented database target. Do not start that Compose MySQL and mistake it for the native database.

## 2. Import the Maven project

1. In IntelliJ, choose **File > Open** and open the repository's `backend\pom.xml` as a Maven project.
   - To keep the docs and other monorepo folders in the project view, open the repository root first, then add `backend\pom.xml` from the Maven tool window.
2. Allow Maven to import all reactor modules. Confirm `backend\services` modules and `backend\database-migration` appear in the Maven tool window.
3. Open **File > Project Structure** and set the Project SDK to JDK 25.
4. In Maven settings, set the importer and runner JDK to the same JDK 25 installation.
5. From the Maven tool window, run `Lifecycle > test` or, from the repository root PowerShell terminal, run:

   ```powershell
   mvn -B --no-transfer-progress -f backend\pom.xml test
   ```

6. Resolve Maven import/build errors before creating application run configurations. Do not add a new JDK or dependency version just to bypass a mismatch.

## 3. Configure IntelliJ run configurations

Create one configuration per long-running service:

1. Open **Run > Edit Configurations...** and select **+**.
2. For IntelliJ Ultimate, choose **Spring Boot**. Otherwise choose **Application**.
3. Set the **Main class** and **Use classpath of module** from the table below. Pick the matching Maven module in IntelliJ's module selector.
4. Set the active profile to `dev`:
   - In a Spring Boot configuration, set **Active profiles** to `dev`.
   - In an Application configuration, add `--spring.profiles.active=dev` to **Program arguments**.
5. Add the common client environment variables from Section 4, plus any service-specific variables.
6. Keep these run configurations local if they contain secret values. Do not store passwords in tracked `.run` files, shared `.idea` files, source, or screenshots.
7. Save each configuration with a clear name, for example `ShopCentral - Auth Service`.

The Config Server itself uses its `native` profile and classpath `config-repo`; start it without setting the service profile to `dev`. It still serves the `dev` configuration requested by its clients.

## 4. Configure local environment variables

Use IntelliJ's **Run/Debug Configuration > Environment variables** field, or a trusted local secret store/user-level environment. Do not put secret values in this document or commit them.

### Config Server run configuration

Set these variables on the **Config Server** configuration. Its `application.yml` requires the secret overrides at startup:

| Variable | Local value/purpose |
|---|---|
| `CONFIG_SERVER_USERNAME` | Config Server Basic-auth user; default username is `shopcentral-config`, but set it explicitly so clients match |
| `CONFIG_SERVER_PASSWORD` | Strong local-only Config Server password; required |
| `SHOPCENTRAL_AUTH_DB_PASSWORD` | Local MySQL password used for auth schema access |
| `SHOPCENTRAL_USER_DB_PASSWORD` | Local MySQL password used for user schema access |
| `SHOPCENTRAL_PRODUCT_DB_PASSWORD` | Local MySQL password used for product schema access |
| `SHOPCENTRAL_CART_DB_PASSWORD` | Local MySQL password used for cart schema access |
| `SHOPCENTRAL_ORDER_DB_PASSWORD` | Local MySQL password used for order schema access |
| `SHOPCENTRAL_PAYMENT_DB_PASSWORD` | Local MySQL password used for payment schema access |
| `SHOPCENTRAL_MIGRATION_DB_PASSWORD` | Local MySQL password used by the migration runner |
| `SHOPCENTRAL_JWT_SECRET` | Local-only random signing secret; use the same value wherever the user-service `JWT_SECRET` is required |
| `SHOPCENTRAL_INTERNAL_SERVICE_TOKEN` | Strong local-only service-to-service token |
| `SHOPCENTRAL_MOCK_WEBHOOK_SECRET` | Strong local-only mock webhook signing secret |

For the documented local setup, the seven database password values should match the password for the local MySQL account used by the profile. The Config Server's `dev` settings currently use `root` as the username. Do not use this local arrangement in a deployed environment.

### Common client variables

Set these on the **migration runner** and each service that loads remote config:

| Variable | Value |
|---|---|
| `CONFIG_SERVER_URI` | `http://localhost:8888` |
| `CONFIG_SERVER_USERNAME` | Same value as the Config Server run configuration |
| `CONFIG_SERVER_PASSWORD` | Same value as the Config Server run configuration |

Use profile `dev` for service clients and the migration runner. The Config Server must already be responding on `localhost:8888`.

### Service-specific variables

- **User Service:** also set `JWT_SECRET` to the same value as `SHOPCENTRAL_JWT_SECRET`; its current JWT decoder reads this environment property directly.
- **Swagger Service:** set `SWAGGER_SERVICE_USERNAME` and `SWAGGER_SERVICE_PASSWORD` to local-only credentials.
- **Notification Service:** set `KAFKA_BOOTSTRAP_SERVERS` if Kafka is not at `localhost:9092`.
- **Sample Data Loader (optional):** set `SAMPLE_DATA_DB_PASSWORD`; its username defaults to `root`, and it connects only to loopback MySQL.

If a service reports an unresolved placeholder or a missing secret, check the exact variable name in the service's Config Server profile and startup error. Never paste secret values into logs or issue reports.

## 5. Start services in dependency order

Keep each long-running service in its own IntelliJ Run/Debug tab. Start one at a time and verify it before moving to the next.

### Step 1: MySQL

Start the host's native MySQL service and verify it is listening on `localhost:3306`. Do not use the optional Compose database on `3307` for the default configuration.

### Step 2: Config Server

Run:

- Main class: `com.shopcentral.config.ConfigServiceApplication`
- Module: `services/config-service`
- Default port: `8888`
- Profile: leave unset; its main application configuration uses the `native` Config Server profile.

Check the IntelliJ console for a successful application startup and no missing environment variables. Then verify:

```powershell
Invoke-RestMethod http://localhost:8888/actuator/health
```

Do not start the migration runner or clients until the Config Server is listening and healthy.

### Step 3: Flyway Migration job

Run once when the local database needs schema creation or migrations:

- Main class: `com.shopcentral.dbmigration.ShopCentralDbMigrationApplication`
- Module: `database-migration`
- Profile: `dev`
- Client Config Server variables: required
- HTTP port: none expected; this is a migration job, not a long-running API.

Watch the console for Flyway validation/migration completion and a successful process exit. Do not run it repeatedly as a substitute for application startup, and never point it at QA/UAT/production from a local IDE run configuration.

### Step 4: Optional sample fixture loader

Only run this against the isolated local database when you want sample accounts/products:

- Main class: `com.shopcentral.sampledata.SampleDataLoaderApplication`
- Module: `sample-data`
- Environment: `SAMPLE_DATA_DB_PASSWORD`
- HTTP port: none; it inserts/validates fixtures and exits.

The loader uses allow-listed local `shopcentral_*` schemas and refuses conflicting/partial data. Review [Sample Data Loader](../../backend/sample-data/README.md) before running it. Do not use the local fixture accounts outside local development.

### Step 5: Core API services

Create a separate `dev` configuration for each service. Start them in this recommended order so downstream targets exist before you exercise flows:

| Order | Service | Main class | Module | Port | Health check |
|---:|---|---|---|---:|---|
| 1 | Auth | `com.shopcentral.auth.AuthServiceApplication` | `services/auth-service` | 8081 | `http://localhost:8081/actuator/health` |
| 2 | User | `com.shopcentral.userservice.UserServiceApplication` | `services/user-service` | 8082 | `http://localhost:8082/actuator/health` |
| 3 | Product | `com.shopcentral.product.ProductServiceApplication` | `services/product-service` | 8083 | `http://localhost:8083/actuator/health` |
| 4 | Cart | `com.shopcentral.cart.CartServiceApplication` | `services/cart-service` | 8084 | `http://localhost:8084/actuator/health` |
| 5 | Order | `com.shopcentral.order.OrderServiceApplication` | `services/order-service` | 8085 | `http://localhost:8085/actuator/health` |
| 6 | Payment | `com.shopcentral.payment.PaymentServiceApplication` | `services/payment-service` | 8086 | `http://localhost:8086/actuator/health` |

For every service:

1. Confirm the Config Server and database are healthy.
2. Run the configuration with profile `dev` and the common Config Server client environment variables.
3. Check IntelliJ's Run console for remote config load, database connection, and the expected listening port.
4. Request its health URL before starting the next dependent service.

The service order is a convenient local workflow, not a guarantee that every service has a runtime dependency on every earlier service.

### Step 6: Notification Service (optional)

Notification is an internal Kafka consumer, not a public Gateway API. Start it only if Kafka is available:

- Main class: `com.shopcentral.notification.NotificationServiceApplication`
- Module: `services/notification-service`
- Port: 8087
- Health: `http://localhost:8087/internal/health`
- Kafka default: `localhost:9092`

The local Compose file currently defines MySQL only; it does not start Kafka. Without a local broker, skip Notification unless you intentionally want to observe its broker connection failure. Its test endpoint is `POST http://localhost:8087/internal/test-notifications` and should remain local/private.

### Step 7: API Gateway

Run:

- Main class: `com.shopcentral.gateway.ApiGatewayApplication`
- Module: `services/api-gateway`
- Profile: `dev`
- Port: 8080
- Health: `http://localhost:8080/actuator/health`

Start it after the API services so the configured route destinations are available. Browser/API-client flows should use `http://localhost:8080`; direct service ports are for local diagnostics only.

### Step 8: On-demand Swagger Service (optional)

Start this only when exploring APIs:

- Main class: `com.shopcentral.swagger.SwaggerServiceApplication`
- Module: `services/swagger-service`
- Profile: `dev`
- Port: 8090
- Health: `http://localhost:8090/actuator/health`
- UI: `http://localhost:8090/swagger-ui/index.html`
- Credentials: `SWAGGER_SERVICE_USERNAME` and `SWAGGER_SERVICE_PASSWORD`

The service needs Config Server, the six public API services, and the Gateway to use the aggregate specs and “Try it out”. Authenticate when prompted. Stop it after testing; it is not a Gateway route.

There is no `discovery-service` module in the current Maven reactor. Do not try to create a run configuration for it just because it appears as a target in architecture documentation.

## 6. Monitor processes and verify health

### IntelliJ monitoring

- Use the **Run** tool window to monitor each service's console. Keep one tab per process so the failing service's startup exception is visible.
- Use the **Services** tool window/Run Dashboard if available to see multiple configurations and their running/stopped states.
- Use **Debug** instead of **Run** when stepping through code; set breakpoints in the owning controller/service and inspect the Debug tool window.
- A process showing as running does not prove its dependencies are healthy. Check the service's health endpoint and logs.
- Use the Stop button on the specific run configuration. Avoid terminating unrelated Java processes.

### PowerShell health sweep

Run after starting the relevant applications:

```powershell
$healthUrls = @(
    "http://localhost:8888/actuator/health",
    "http://localhost:8081/actuator/health",
    "http://localhost:8082/actuator/health",
    "http://localhost:8083/actuator/health",
    "http://localhost:8084/actuator/health",
    "http://localhost:8085/actuator/health",
    "http://localhost:8086/actuator/health",
    "http://localhost:8080/actuator/health",
    "http://localhost:8090/actuator/health"
)

foreach ($url in $healthUrls) {
    try {
        $result = Invoke-RestMethod -Uri $url -TimeoutSec 3
        Write-Output "$url : $($result.status)"
    }
    catch {
        Write-Output "$url : unavailable - $($_.Exception.Message)"
    }
}
```

The list includes optional Swagger; remove that URL if Swagger is stopped. Check Notification separately at `http://localhost:8087/internal/health` when it is running.

### Useful local checks

- Gateway health: `http://localhost:8080/actuator/health`
- Swagger UI (on demand): `http://localhost:8090/swagger-ui/index.html`
- Notification health (requires service): `http://localhost:8087/internal/health`
- MySQL: use IntelliJ's Database tool window or a local MySQL client to confirm the six `shopcentral_*_schema` databases exist after migration.
- API journeys: use the Swagger Service for interactive testing or an HTTP client pointed at the Gateway. Follow the [Frontend/API Guide](../architecture/FRONTEND-FLOWS-AND-API-GUIDE.md) for routes and auth requirements.

## 7. Stop and restart

Stop only the processes you started, in reverse order:

1. Swagger Service.
2. API Gateway.
3. Payment, Order, Cart, Product, User, and Auth services.
4. Notification, if started.
5. Config Server last.

The migration runner and sample loader should exit after their job. Do not stop or restart MySQL unless you own that local instance and have confirmed no other work depends on it.

## 8. Troubleshooting

| Symptom | First checks |
|---|---|
| Client fails before opening its port | Confirm Config Server is healthy at `8888`, credentials match, `CONFIG_SERVER_URI` is correct, and profile is `dev`. Read the earliest config/bootstrap exception in that service's Run console. |
| Config Server fails to start | Check all required `SHOPCENTRAL_*` DB passwords and JWT/internal/webhook secrets are set, plus `CONFIG_SERVER_PASSWORD`. Verify port `8888` is free. The earlier runtime attempt was not verified as healthy, so do not proceed on the assumption that a passing Config Server test means the listener is available. |
| `Communications link failure` / DB auth failure | Verify native MySQL is listening on `3306`, credentials match local MySQL, and schemas were migrated. Do not silently switch to Compose port `3307`. |
| `Address already in use` | Find which process owns the specific port (`8888`, `8080`-`8087`, or `8090`) and stop only the intended IntelliJ run configuration. |
| JWT configuration error | Confirm Config Server received `SHOPCENTRAL_JWT_SECRET`; for User Service also set `JWT_SECRET` to the exact same value. Use a sufficiently long random local secret, not a checked-in example. |
| Internal request gets connection refused | Start the target service at the configured port and check its health/logs. The Gateway does not make an unavailable downstream service healthy. |
| Notification has Kafka connection/consumer errors | Start Kafka at `localhost:9092` or set `KAFKA_BOOTSTRAP_SERVERS`; the current local Compose file does not provide Kafka. |
| Swagger UI loads but specs fail | Confirm all six API services are running and their private OpenAPI JSON is available to the Swagger Service; confirm Gateway is running for “Try it out”. Check Swagger credentials and its console. |
| IntelliJ cannot find the main class/module | Reimport `backend\pom.xml`, wait for Maven sync, choose the correct service module classpath, and verify JDK 25 is selected for Project SDK and Maven. |

Do not retry a failing service indefinitely. Capture the first meaningful startup exception, resolve that cause, and then start the service again.
