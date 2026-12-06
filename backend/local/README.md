# Local backend setup

The local development database is the MySQL instance installed on the host at `localhost:3306`; Docker is not used for MySQL. The verified local instance is MySQL 8.0.37. The migration runner creates and updates the six `shopcentral_*_schema` databases on that instance.

## Configuration Server

Start `config-service` before the migration runner or application services. It serves the `dev`, `qa`, `uat`, and `prod` property sets from its classpath configuration repository on `localhost:8888`. The service binds to loopback by default and requires Basic-auth credentials.

Before starting it, provide these environment variables in the same PowerShell session:

- `CONFIG_SERVER_USERNAME` and `CONFIG_SERVER_PASSWORD`
- `SHOPCENTRAL_AUTH_DB_PASSWORD`, `SHOPCENTRAL_USER_DB_PASSWORD`, `SHOPCENTRAL_PRODUCT_DB_PASSWORD`, `SHOPCENTRAL_CART_DB_PASSWORD`, `SHOPCENTRAL_ORDER_DB_PASSWORD`, `SHOPCENTRAL_PAYMENT_DB_PASSWORD`, and `SHOPCENTRAL_MIGRATION_DB_PASSWORD`
- `SHOPCENTRAL_JWT_SECRET`, `SHOPCENTRAL_INTERNAL_SERVICE_TOKEN`, and `SHOPCENTRAL_MOCK_WEBHOOK_SECRET`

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

## Migrate and seed

From the repository's `backend` directory, run the Config Server first, then the Flyway migration runner with the `dev` profile. The migration runner obtains JDBC URL, username, and password from Config Server; it creates the schemas if they do not exist. Check the process exit code and Flyway output before starting services.

Run the sample-data loader only when its safety checks confirm the database is in a supported state. It intentionally refuses to overwrite conflicting or partial fixture data. It is not a Flyway migration and must never be run against QA, UAT, or production.

## Profiles and deployment

`dev` targets native `localhost:3306` and the local service URLs. `qa`, `uat`, and `prod` use separately configured database hosts, service URLs, and per-service database accounts. Supply their credentials and secret values through the deployment secret manager; do not reuse local `root` credentials. No profile uses a Docker MySQL container by default.
