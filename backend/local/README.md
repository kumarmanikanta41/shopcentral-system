# Local backend setup

For importing the Maven reactor into IntelliJ and manually starting/monitoring each module, see [INTELLIJ-MANUAL-SERVICE-STARTUP.md](../../docs/development/INTELLIJ-MANUAL-SERVICE-STARTUP.md).

The local development database is the MySQL instance installed on the host at `localhost:3306`; Docker is not used for MySQL. The verified local instance is MySQL 8.0.37. The migration runner creates and updates the six `shopcentral_*_schema` databases on that instance.

## Configuration Server

Start `config-service` before the migration runner or application services. It serves the `dev`, `qa`, `uat`, and `prod` property sets from its classpath configuration repository on `localhost:8888`. The service binds to loopback by default and requires Basic-auth credentials.

Before starting it, provide these environment variables in the same PowerShell session:

- `CONFIG_SERVER_USERNAME` and `CONFIG_SERVER_PASSWORD`
- `SHOPCENTRAL_AUTH_DB_PASSWORD`, `SHOPCENTRAL_USER_DB_PASSWORD`, `SHOPCENTRAL_PRODUCT_DB_PASSWORD`, `SHOPCENTRAL_CART_DB_PASSWORD`, `SHOPCENTRAL_ORDER_DB_PASSWORD`, `SHOPCENTRAL_PAYMENT_DB_PASSWORD`, and `SHOPCENTRAL_MIGRATION_DB_PASSWORD`
- `SHOPCENTRAL_JWT_SECRET`, `SHOPCENTRAL_INTERNAL_SERVICE_TOKEN`, and `SHOPCENTRAL_MOCK_WEBHOOK_SECRET`
- `SWAGGER_SERVICE_USERNAME` and `SWAGGER_SERVICE_PASSWORD` when running the Swagger Service

For local development, set each `SHOPCENTRAL_*_DB_PASSWORD` value to the password for the local MySQL `root` account. Use unique strong values for the Config Server password, JWT signing key, internal service token, and webhook secret. Keep secrets in the process environment or an ignored local secret store; never commit them.

The application clients use `CONFIG_SERVER_URI` (default `http://localhost:8888`) and the same Config Server username/password. Normal `dev` startup requires the Config Server; tests use an isolated `test` profile and do not contact it.

From the `backend` directory, start the Config Server in one terminal and leave it running:

```powershell
mvn -f pom.xml -pl services/config-service spring-boot:run
```

In another terminal, provide the same Config Server credentials and database secrets, then run migrations:

```powershell
mvn -f pom.xml -pl database-migration spring-boot:run "-Dspring-boot.run.profiles=dev"
```

The default Config Server bind address is loopback. For QA/UAT/production, set `CONFIG_SERVER_BIND_ADDRESS` to a private, reachable interface and restrict inbound access to application clients; never expose the configuration endpoint publicly.

## On-demand Swagger testing

The six API services publish OpenAPI JSON for the private Swagger Service to aggregate, but their Swagger UIs are disabled. Keep service ports private; do not expose their `/v3/api-docs` endpoints through public ingress. The Swagger Service itself uses HTTP Basic authentication and defaults to loopback on port `8090`.

From `backend`, start it only while needed:

```powershell
mvn -f pom.xml -pl services/swagger-service spring-boot:run "-Dspring-boot.run.profiles=dev"
```

Open `http://localhost:8090/swagger-ui/index.html`, authenticate with the Swagger Service credentials, and select the API from the dropdown. “Try it out” targets the configured API Gateway URL, so browser API calls remain on the Gateway. Stop the process with `Ctrl+C`; the Swagger UI URL then stops responding. The Gateway does not proxy Swagger paths.

For QA/UAT/production, use the matching Spring profile and supply `SHOPCENTRAL_QA_GATEWAY_PUBLIC_URL`, `SHOPCENTRAL_UAT_GATEWAY_PUBLIC_URL`, or `SHOPCENTRAL_PROD_GATEWAY_PUBLIC_URL` to point “Try it out” at that environment's browser-reachable Gateway. Provide the Swagger credentials from the environment's secret manager. Set `SWAGGER_SERVICE_BIND_ADDRESS` to a private interface only when needed, and expose the service through VPN, port-forwarding, or an authenticated TLS ingress with restricted access. Never publish it to the public internet. Stop/remove the service after testing.

## Migrate and seed

From the repository's `backend` directory, run the Config Server first, then the Flyway migration runner with the `dev` profile. The migration runner obtains JDBC URL, username, and password from Config Server; it creates the schemas if they do not exist. Check the process exit code and Flyway output before starting services.

Run the sample-data loader only when its safety checks confirm the database is in a supported state. It intentionally refuses to overwrite conflicting or partial fixture data. It is not a Flyway migration and must never be run against QA, UAT, or production.

## Profiles and deployment

`dev` targets native `localhost:3306` and the local service URLs. `qa`, `uat`, and `prod` use separately configured database hosts, service URLs, and per-service database accounts. Supply their credentials and secret values through the deployment secret manager; do not reuse local `root` credentials. No profile uses a Docker MySQL container by default.
