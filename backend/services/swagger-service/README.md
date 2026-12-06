# ShopCentral Swagger Service

On-demand, authenticated Swagger UI for the six public ShopCentral APIs. The service obtains per-environment service URLs from Config Server, fetches each private `/v3/api-docs` document server-side, and rewrites its OpenAPI `servers` entry to the selected environment's API Gateway URL. This keeps Swagger “Try it out” traffic on the Gateway.

The Swagger UIs in individual API services are disabled. Their OpenAPI JSON endpoints remain available only on private service networks for aggregation; do not expose service ports or `/v3/api-docs` through public ingress. Notification is omitted because it is an internal service and is not routed through the Gateway.

## Local use

Start Config Server and the six APIs first. From the `backend` directory, set `CONFIG_SERVER_USERNAME`, `CONFIG_SERVER_PASSWORD`, `SWAGGER_SERVICE_USERNAME`, and `SWAGGER_SERVICE_PASSWORD` in the process environment, then start:

```powershell
mvn -f pom.xml -pl services/swagger-service spring-boot:run "-Dspring-boot.run.profiles=dev"
```

Open `http://localhost:8090/swagger-ui/index.html` and authenticate. The local profile points “Try it out” at `http://localhost:8080`. Stop the process when testing is finished; the Swagger UI URL then becomes unavailable. No Swagger routes are configured in the API Gateway.

## QA, UAT, and production testing

Select the matching profile with `SPRING_PROFILES_ACTIVE=qa`, `uat`, or `prod`. Provide the Swagger credentials through the environment's secret manager. Set `SHOPCENTRAL_QA_GATEWAY_PUBLIC_URL`, `SHOPCENTRAL_UAT_GATEWAY_PUBLIC_URL`, or `SHOPCENTRAL_PROD_GATEWAY_PUBLIC_URL` to that environment's browser-reachable Gateway base URL.

The service binds to loopback by default. For a remote environment, set `SWAGGER_SERVICE_BIND_ADDRESS` only as required for access through a VPN, private port-forward, or authenticated TLS ingress. Restrict access to approved testers, never expose the service publicly, and stop/remove it when the testing window ends.

## Verification

The integration tests verify that Swagger UI and the spec proxy require authentication, valid service specs are proxied with the Gateway URL, unknown service names return `404`, and unavailable upstream specs return `502`.
