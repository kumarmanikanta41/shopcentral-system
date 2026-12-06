# ShopCentral Local Flow Testing Guide

This guide covers the implemented backend using the existing host MySQL database. It does not use Docker. Run all commands from the `github-repo` directory unless a command explicitly changes directory.

## 1. Prerequisites and database setup

- Java 25, Maven 3.9+, and local MySQL 8+.
- MySQL reachable at `localhost:3306`.
- The six `shopcentral_*_schema` databases already migrated.
- A local MySQL password available in the current PowerShell process. Do not save credentials in this repository.

Set the database password and apply migrations only if needed:

```powershell
$env:DB_PASSWORD = "<your-local-mysql-password>"
mvn -f backend\database-migration\pom.xml spring-boot:run "-Dspring-boot.run.profiles=dev"
```

The migration runner creates/updates only its six allow-listed prefixed schemas. Never use `flyway clean`, drop schemas, or delete existing rows for test setup.

Load local fixture data if it is not already present:

```powershell
$env:SAMPLE_DATA_DB_PASSWORD = $env:DB_PASSWORD
mvn -f backend\sample-data\pom.xml clean package
java -jar backend\sample-data\target\shopcentral-sample-data-1.0.0-SNAPSHOT.jar
```

The loader is insert-only and idempotent. It reports a no-op when the full fixture set already exists and fails safely on partial/conflicting fixture rows. See [sample-data/README.md](../../backend/sample-data/README.md) for schema restrictions and per-table counts.

## 2. Build and start the API services

Build the reactor:

```powershell
mvn -f backend\pom.xml package
```

In the same PowerShell process that will start the services, set a local DB password and generate three session-only secrets. The JWT key must be shared unchanged by auth, gateway, and all resource services. Do not put secret values in source or documentation.

```powershell
$env:DB_USERNAME = "root"
$env:DB_PASSWORD = "<your-local-mysql-password>"
$env:OPENAPI_ENABLED = "true"

$bytes = New-Object byte[] 32
$rng = [Security.Cryptography.RandomNumberGenerator]::Create()
$rng.GetBytes($bytes)
$env:JWT_SECRET = [Convert]::ToBase64String($bytes)
$rng.GetBytes($bytes)
$env:INTERNAL_SERVICE_TOKEN = [Convert]::ToBase64String($bytes)
$rng.GetBytes($bytes)
$env:PAYMENT_MOCK_WEBHOOK_SECRET = [Convert]::ToBase64String($bytes)
$rng.Dispose()
```

The easiest option is to launch the services as child processes from the configured PowerShell window so they inherit the same session-only secrets. From the repository root:

```powershell
$servicesRoot = (Resolve-Path .\backend\services).Path
$logRoot = Join-Path $env:TEMP ("shopcentral-local-" + [guid]::NewGuid().ToString("N"))
New-Item -ItemType Directory -Path $logRoot | Out-Null
$launches = @(
    @{ Name="auth-service"; Jar="auth-service-1.0.0-SNAPSHOT.jar"; Profile="" },
    @{ Name="user-service"; Jar="shopcentral-user-service-1.0.0-SNAPSHOT.jar"; Profile="" },
    @{ Name="product-service"; Jar="product-service-1.0.0-SNAPSHOT.jar"; Profile="" },
    @{ Name="cart-service"; Jar="cart-service-1.0.0-SNAPSHOT.jar"; Profile="dev" },
    @{ Name="order-service"; Jar="order-service-1.0.0-SNAPSHOT.jar"; Profile="" },
    @{ Name="payment-service"; Jar="payment-service-1.0.0-SNAPSHOT.jar"; Profile="" },
    @{ Name="api-gateway"; Jar="shopcentral-api-gateway-1.0.0-SNAPSHOT.jar"; Profile="local" }
)
$servicePids = @()
foreach ($service in $launches) {
    $directory = Join-Path $servicesRoot $service.Name
    $arguments = @("-jar", (Join-Path (Join-Path $directory "target") $service.Jar))
    if ($service.Profile) { $arguments += "--spring.profiles.active=$($service.Profile)" }
    $process = Start-Process -FilePath (Get-Command java).Source -ArgumentList $arguments `
        -WorkingDirectory $directory `
        -RedirectStandardOutput (Join-Path $logRoot ($service.Name + ".out.log")) `
        -RedirectStandardError (Join-Path $logRoot ($service.Name + ".err.log")) `
        -WindowStyle Hidden -PassThru
    $servicePids += [pscustomobject]@{ Name=$service.Name; Id=$process.Id }
}
$servicePids | Format-Table
```

The service ports are `8081` through `8086`; the gateway is `8080`. Cart requires the `dev` profile for its local JDBC URL. The gateway requires `local` for its route table. Payment-service calls order-service directly at `http://localhost:8085`; order-service calls cart, product/inventory, and user services at their local defaults. The gateway routes both `/api/v1/admin/users/**` and `/api/v1/admin/orders/**`.

Check health before testing:

```powershell
8080,8081,8082,8083,8084,8085,8086 | ForEach-Object {
    Invoke-RestMethod "http://localhost:$_/actuator/health"
}
```

OpenAPI/Swagger is service-owned, not aggregated by the gateway:

- Auth: `http://localhost:8081/swagger-ui/index.html`
- User: `http://localhost:8082/swagger-ui/index.html`
- Product/inventory: `http://localhost:8083/swagger-ui/index.html`
- Cart: `http://localhost:8084/swagger-ui/index.html`
- Order: `http://localhost:8085/swagger-ui/index.html`
- Payment: `http://localhost:8086/swagger-ui/index.html`

For notification, see [Notification limitations](#10-notification-limitation). The service uses Kafka and is not required for the HTTP checkout tests below.

## 3. Fixture accounts

All fixture accounts use the local-only password `ShopCentral-Sample-Only-2026!`:

| Test actor | Example account | Typical test |
|---|---|---|
| Customer | `sample.user-01@example.test` | Profile, catalog/cart, checkout, own orders |
| Customer (second identity) | `sample.user-02@example.test` | Cross-account access denial |
| Customer administrator | `sample.admin-01@example.test` | Account search/status administration |
| Access administrator | `sample.access-admin-01@example.test` | Audited role grants/revocation |
| Order manager | `sample.order-manager-01@example.test` | Order search and fulfillment transitions |

The fixture catalogue also contains specialist test roles. Their `is_assignable` records remain false for ordinary role administration; fixture assignments do not activate them for production provisioning. Never use these accounts or credentials outside local development/testing.

## 4. Login, identity, profile, address, catalog, and cart

Authenticate a customer through the gateway. Auth endpoints return a token object directly:

```powershell
$base = "http://localhost:8080"
$credentials = @{ email = "sample.user-01@example.test"; password = "ShopCentral-Sample-Only-2026!" } |
    ConvertTo-Json -Compress
$customer = Invoke-RestMethod -Method Post -Uri "$base/api/v1/auth/login" `
    -ContentType "application/json" -Body $credentials
$customerHeaders = @{ Authorization = "Bearer $($customer.accessToken)" }
```

Expected: `roles` contains `ROLE_USER`. Use the same token for customer-owned operations:

```powershell
Invoke-RestMethod "$base/api/v1/auth/me" -Headers $customerHeaders
Invoke-RestMethod "$base/api/v1/users/me" -Headers $customerHeaders
Invoke-RestMethod "$base/api/v1/users/me/addresses" -Headers $customerHeaders
Invoke-RestMethod "$base/api/v1/products/8500001"
Invoke-RestMethod "$base/api/v1/cart" -Headers $customerHeaders
```

Expected: the profile and addresses belong to the authenticated subject; product `8500001` is an active fixture product; the cart response is an envelope with `data.items`. The fixture shipping address for the first customer is `8100001`.

Refresh tokens rotate once and logout revokes the active refresh token. Use a separate login session for this check:

```powershell
$session = Invoke-RestMethod -Method Post -Uri "$base/api/v1/auth/login" `
    -ContentType "application/json" -Body $credentials
$rotated = Invoke-RestMethod -Method Post -Uri "$base/api/v1/auth/refresh" `
    -ContentType "application/json" `
    -Body (@{ refreshToken=$session.refreshToken } | ConvertTo-Json -Compress)
$sessionHeaders = @{ Authorization = "Bearer $($rotated.accessToken)" }
Invoke-RestMethod -Method Post -Uri "$base/api/v1/auth/logout" -Headers $sessionHeaders `
    -ContentType "application/json" `
    -Body (@{ refreshToken=$rotated.refreshToken } | ConvertTo-Json -Compress)
```

Expected: refresh returns a new access/refresh token pair; logout returns `204`. Reusing either consumed/revoked refresh token must fail. Logging out revokes refresh capability; an already-issued access token remains valid until its short expiry.

To exercise public registration and self-service writes, use a unique email:

```powershell
$email = "local-flow-$([guid]::NewGuid().ToString('N'))@example.test"
$password = "ShopCentral-Flow-2026!"
$registered = Invoke-RestMethod -Method Post -Uri "$base/api/v1/auth/register" `
    -ContentType "application/json" -Body (@{ email=$email; password=$password } | ConvertTo-Json -Compress)
$newUserHeaders = @{ Authorization = "Bearer $($registered.accessToken)" }

Invoke-RestMethod -Method Put -Uri "$base/api/v1/users/me" -Headers $newUserHeaders `
    -ContentType "application/json" `
    -Body (@{ firstName="Flow"; lastName="Tester"; phoneE164="+14155550199" } | ConvertTo-Json -Compress)

$address = Invoke-RestMethod -Method Post -Uri "$base/api/v1/users/me/addresses" -Headers $newUserHeaders `
    -ContentType "application/json" `
    -Body (@{
        addressType="SHIPPING"; recipientName="Flow Tester"; phoneE164="+14155550199"
        addressLine1="1 Test Street"; locality="Testville"; postalCode="94105"
        countryCode="US"; defaultAddress=$true
    } | ConvertTo-Json -Compress)
Invoke-RestMethod -Method Delete -Uri "$base/api/v1/users/me/addresses/$($address.id)" `
    -Headers $newUserHeaders
```

Expected: registration returns `ROLE_USER` only; profile/address writes affect only that account. The address deletion returns `204`. Test-generated accounts are not automatically deleted; disable them after testing rather than deleting records.

## 5. Checkout and idempotent retry

The order endpoint reads the caller's current cart and trusted variant/address data. It requires the caller's shipping address ID and an idempotency key; do not send prices or user IDs.

```powershell
$checkoutKey = "checkout-$([guid]::NewGuid().ToString('N'))"
$checkoutBody = @{ shippingAddressId = 8100001 } | ConvertTo-Json -Compress
$orderResult = Invoke-RestMethod -Method Post -Uri "$base/api/v1/orders" `
    -Headers ($customerHeaders + @{ "Idempotency-Key" = $checkoutKey }) `
    -ContentType "application/json" -Body $checkoutBody
$orderId = $orderResult.data.order.id
$orderResult.data.order.status
```

Expected: a newly created order is `CONFIRMED` after inventory reservation. Repeat the exact request with the same key and body:

```powershell
$retry = Invoke-RestMethod -Method Post -Uri "$base/api/v1/orders" `
    -Headers ($customerHeaders + @{ "Idempotency-Key" = $checkoutKey }) `
    -ContentType "application/json" -Body $checkoutBody
$retry.data.order.id -eq $orderId
```

Expected: `True`; a changed request under the same active key returns a conflict. Checkout snapshots the address/product values, reserves inventory through product-service, and releases reservations when checkout fails.

## 6. Mock payment capture and inventory commitment

Initiate payment for the order. The returned `providerReference` is intentionally redacted, so retrieve the local mock reference from the payment schema using a local MySQL client:

```powershell
$payment = Invoke-RestMethod -Method Post -Uri "$base/api/v1/payments" `
    -Headers ($customerHeaders + @{ "Idempotency-Key" = "payment-$([guid]::NewGuid().ToString('N'))" }) `
    -ContentType "application/json" -Body (@{ orderId = $orderId } | ConvertTo-Json -Compress)
$paymentId = $payment.data.id

$env:MYSQL_PWD = $env:DB_PASSWORD
$mysql = "C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe"
$providerReference = (& $mysql --user=root --batch --skip-column-names `
    --database=shopcentral_payment_schema `
    --execute="SELECT provider_transaction_id FROM payment_transactions WHERE id=$paymentId").Trim()
Remove-Item Env:MYSQL_PWD
```

Create and sign a local mock capture event. The HMAC must cover the exact compact JSON body sent to the endpoint:

```powershell
$event = [ordered]@{
    eventId = "capture-$([guid]::NewGuid().ToString('N'))"
    eventType = "payment.captured"
    providerTransactionId = $providerReference
    amountMinor = [long]$payment.data.amountMinor
    currencyCode = $payment.data.currencyCode
}
$webhookBody = $event | ConvertTo-Json -Compress
$hmac = New-Object System.Security.Cryptography.HMACSHA256
$hmac.Key = [Text.Encoding]::UTF8.GetBytes($env:PAYMENT_MOCK_WEBHOOK_SECRET)
$signature = "sha256=" + [BitConverter]::ToString(
    $hmac.ComputeHash([Text.Encoding]::UTF8.GetBytes($webhookBody))
).Replace("-", "").ToLowerInvariant()
$hmac.Dispose()
$eventResult = Invoke-RestMethod -Method Post -Uri "$base/api/v1/webhooks/mock" `
    -Headers @{ "X-Mock-Signature" = $signature } `
    -ContentType "application/json" -Body $webhookBody
```

Expected: `eventResult.data.status` is `PROCESSED`; payment status becomes `CAPTURED`; order status becomes `PAID`; the matching inventory reservation becomes `COMMITTED`. Verify the customer-visible state:

```powershell
(Invoke-RestMethod "$base/api/v1/orders/$orderId" -Headers $customerHeaders).data.order.status
(Invoke-RestMethod "$base/api/v1/payments/$paymentId" -Headers $customerHeaders).data.status
```

Expected output: `PAID` and `CAPTURED`. A duplicate webhook event ID is idempotently reported as `DUPLICATE`; an invalid signature is rejected. This is a mock provider flow, not a real payment integration.

For a read-only database check of the reservation:

```powershell
& $mysql --user=root --batch --database=shopcentral_product_schema `
    --execute="SELECT order_id, reservation_status FROM inventory_reservations WHERE order_id=$orderId"
```

## 7. Order-manager fulfillment through the gateway

Use an order in `PAID` state (for example the order from the previous section) and authenticate as the fixture order manager:

```powershell
$manager = Invoke-RestMethod -Method Post -Uri "$base/api/v1/auth/login" `
    -ContentType "application/json" `
    -Body (@{ email="sample.order-manager-01@example.test"; password="ShopCentral-Sample-Only-2026!" } | ConvertTo-Json -Compress)
$managerHeaders = @{ Authorization = "Bearer $($manager.accessToken)" }
```

The token should contain `orders.transition`. Apply only the next allowed transitions:

```powershell
$shipped = Invoke-RestMethod -Method Patch -Uri "$base/api/v1/admin/orders/$orderId/status" `
    -Headers $managerHeaders -ContentType "application/json" `
    -Body (@{ status="SHIPPED"; reason="Local fulfillment test" } | ConvertTo-Json -Compress)
$delivered = Invoke-RestMethod -Method Patch -Uri "$base/api/v1/admin/orders/$orderId/status" `
    -Headers $managerHeaders -ContentType "application/json" `
    -Body (@{ status="DELIVERED"; reason="Local fulfillment test" } | ConvertTo-Json -Compress)
```

Expected: the order proceeds `PAID -> SHIPPED -> DELIVERED`; each transition is recorded in order status history. Skipping a state or attempting to set payment/cancellation statuses through this admin endpoint returns a conflict. The gateway route for `/api/v1/admin/orders/**` is covered by the gateway test.

## 8. Ownership, access administration, and disabled accounts

### Cross-account order access

Log in as `sample.user-02@example.test` and request the order created by user 1:

```powershell
$other = Invoke-RestMethod -Method Post -Uri "$base/api/v1/auth/login" `
    -ContentType "application/json" `
    -Body (@{ email="sample.user-02@example.test"; password="ShopCentral-Sample-Only-2026!" } | ConvertTo-Json -Compress)
$otherHeaders = @{ Authorization = "Bearer $($other.accessToken)" }
Invoke-RestMethod "$base/api/v1/orders/$orderId" -Headers $otherHeaders
```

Expected: `404` (the service does not reveal whether another customer's order exists).

### Role assignment and last-role guard

The access administrator has `access.roles.assign`. A grant requires a reason; staff roles must have a valid expiry no more than 90 days away, and only roles flagged assignable can be granted.

```powershell
$accessAdmin = Invoke-RestMethod -Method Post -Uri "$base/api/v1/auth/login" `
    -ContentType "application/json" `
    -Body (@{ email="sample.access-admin-01@example.test"; password="ShopCentral-Sample-Only-2026!" } | ConvertTo-Json -Compress)
$accessHeaders = @{ Authorization = "Bearer $($accessAdmin.accessToken)" }
$expiry = (Get-Date).ToUniversalTime().AddDays(30).ToString("yyyy-MM-ddTHH:mm:ss.fffZ")
$roleGrant = Invoke-RestMethod -Method Post -Uri "$base/api/v1/admin/users/$($registered.userId)/roles" `
    -Headers $accessHeaders -ContentType "application/json" `
    -Body (@{ roleCode="ROLE_ADMIN"; expiresAt=$expiry; reason="Local role test" } | ConvertTo-Json -Compress)
```

Expected: the assignment response contains `roleCode=ROLE_ADMIN`; a role-audit row is written. For a last-role guard check, revoke the new user's `ROLE_USER` and then attempt to revoke `ROLE_ADMIN`; the latter must return `409`. Restore `ROLE_USER` before revoking `ROLE_ADMIN` so no elevated role remains on the test account.

```powershell
Invoke-WebRequest -Method Delete -Uri "$base/api/v1/admin/users/$($registered.userId)/roles/ROLE_USER?reason=Local%20role%20test" `
    -Headers $accessHeaders
try {
    Invoke-WebRequest -Method Delete -Uri "$base/api/v1/admin/users/$($registered.userId)/roles/ROLE_ADMIN?reason=Last%20role%20guard" `
        -Headers $accessHeaders
    throw "Expected the last-role operation to return 409."
} catch {
    if ([int]$_.Exception.Response.StatusCode -ne 409) { throw }
}
Invoke-RestMethod -Method Post -Uri "$base/api/v1/admin/users/$($registered.userId)/roles" `
    -Headers $accessHeaders -ContentType "application/json" `
    -Body (@{ roleCode="ROLE_USER"; reason="Restore baseline local test role" } | ConvertTo-Json -Compress)
Invoke-WebRequest -Method Delete -Uri "$base/api/v1/admin/users/$($registered.userId)/roles/ROLE_ADMIN?reason=Local%20role%20test%20cleanup" `
    -Headers $accessHeaders
```

### Account search and deactivation

The customer administrator can search and disable an account. For the unique test account created above:

```powershell
$customerAdmin = Invoke-RestMethod -Method Post -Uri "$base/api/v1/auth/login" `
    -ContentType "application/json" `
    -Body (@{ email="sample.admin-01@example.test"; password="ShopCentral-Sample-Only-2026!" } | ConvertTo-Json -Compress)
$adminHeaders = @{ Authorization = "Bearer $($customerAdmin.accessToken)" }
Invoke-RestMethod "$base/api/v1/admin/users?emailPrefix=$email&status=ACTIVE" -Headers $adminHeaders
Invoke-RestMethod -Method Patch -Uri "$base/api/v1/admin/users/$($registered.userId)/status" `
    -Headers $adminHeaders -ContentType "application/json" `
    -Body (@{ status="DISABLED"; reason="Local account lifecycle test" } | ConvertTo-Json -Compress)
```

Expected: the search returns the matching account; deactivation returns `accountStatus=DISABLED`, writes an audit record, revokes refresh tokens, and subsequent login returns `401`. Role changes and account status changes must include meaningful audit reasons.

## 9. Repeatable automated verification

Run the full test suite and package build:

```powershell
mvn -f backend\pom.xml test
mvn -f backend\pom.xml -DskipTests package
```

Focused examples:

```powershell
mvn -f backend\pom.xml -pl services\api-gateway test
mvn -f backend\pom.xml -pl services\order-service,services\payment-service test
```

Unit/controller tests do not replace the live MySQL/API flow. Preserve test reports and redact tokens, passwords, provider references, and personal data from logs before sharing.

## 10. Notification limitation

Notification-service consumes Kafka events and uses only a local mock email/SMS delivery adapter. No Kafka broker was available at `localhost:9092` during the live API verification, so notification startup/delivery is not claimed as live-tested. When a local Kafka broker is separately available, run the notification service with the `local` profile and verify `/actuator/health` and `/internal/health`. Its internal `POST /internal/test-notifications` endpoint returns `202` after sending a fixed message through the mock adapter; this checks the local adapter, not Kafka event consumption. The Kafka consumer path remains covered by automated tests and requires a separately instrumented event-consumer test for live verification. Do not expose these internal endpoints publicly.

## 11. Stop services and protect local data

Stop only the PIDs printed when you started the services:

```powershell
Stop-Process -Id <auth-pid> -Force
Stop-Process -Id <user-pid> -Force
# Repeat for each PID started in this test session.
```

Do not terminate processes by a broad name, drop schemas, or delete fixture/test rows as cleanup. Test runs may leave a test order and a disabled test account; keep test identities clearly separated from real data. Remove process-only secrets when finished:

```powershell
foreach ($name in "DB_PASSWORD","JWT_SECRET","INTERNAL_SERVICE_TOKEN","PAYMENT_MOCK_WEBHOOK_SECRET","OPENAPI_ENABLED","MYSQL_PWD") {
    Remove-Item "Env:$name" -ErrorAction SilentlyContinue
}
```
