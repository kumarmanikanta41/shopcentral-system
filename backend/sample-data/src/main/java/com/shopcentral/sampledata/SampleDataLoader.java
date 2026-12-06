package com.shopcentral.sampledata;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.Date;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongFunction;

public final class SampleDataLoader {

    private static final int BATCH_SIZE = 1000;
    private static final List<String> STATES =
            List.of("PENDING", "CONFIRMED", "PAID", "SHIPPED", "DELIVERED", "CANCELLED");
    private static final String[] OPTION_VALUES = {"S", "M", "L"};
    private static final LocalDateTime FIXTURE_TIME = LocalDateTime.of(2025, 1, 15, 12, 0);

    private final JdbcEndpoint endpoint;
    private final String username;
    private final String password;

    public SampleDataLoader(JdbcEndpoint endpoint, String username, String password) {
        this.endpoint = endpoint;
        this.username = username;
        this.password = password;
    }

    public boolean load() throws SQLException {
        Map<String, Connection> connections = new LinkedHashMap<>();
        try {
            for (String schema : FixtureData.SCHEMAS) {
                Connection connection = DriverManager.getConnection(endpoint.urlForSchema(schema), username, password);
                connections.put(schema, connection);
                verifySelectedSchema(connection, schema);
                connection.setAutoCommit(false);
            }

            assertRequiredTables(connections);
            Map<String, Integer> roleIds = readAndValidateRoles(connections.get("shopcentral_auth_schema"));
            boolean alreadyComplete = isCompleteOrEmpty(connections);
            if (alreadyComplete) {
                verifyCompleteFixtureIdentities(connections);
                connections.values().forEach(SampleDataLoader::rollbackQuietly);
                return false;
            }

            seedAuth(connections.get("shopcentral_auth_schema"), roleIds);
            seedUsers(connections.get("shopcentral_user_schema"));
            seedProducts(connections.get("shopcentral_product_schema"));
            seedCarts(connections.get("shopcentral_cart_schema"));
            seedOrders(connections.get("shopcentral_order_schema"));
            seedPayments(connections.get("shopcentral_payment_schema"));
            if (!isCompleteOrEmpty(connections)) {
                throw new SQLException("Sample fixture counts did not match the expected totals");
            }
            verifyCompleteFixtureIdentities(connections);
            for (Connection connection : connections.values()) {
                connection.commit();
            }
            return true;
        } catch (SQLException | RuntimeException exception) {
            for (Connection connection : connections.values()) {
                rollbackQuietly(connection);
            }
            throw exception;
        } finally {
            for (Connection connection : connections.values()) {
                try {
                    connection.close();
                } catch (SQLException ignored) {
                    // Closing one local connection must not hide the original result.
                }
            }
        }
    }

    private static void verifySelectedSchema(Connection connection, String expected) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("SELECT DATABASE()");
             ResultSet resultSet = statement.executeQuery()) {
            if (!resultSet.next() || !expected.equals(resultSet.getString(1))) {
                throw new SQLException("Refusing to write: selected database did not match " + expected);
            }
        }
    }

    private static void assertRequiredTables(Map<String, Connection> connections) throws SQLException {
        Map<String, List<String>> required = new LinkedHashMap<>();
        required.put("shopcentral_auth_schema", List.of(
                "users", "roles", "permissions", "user_roles", "role_permissions", "user_role_audit",
                "user_account_audit", "refresh_tokens", "password_reset_tokens", "email_verification_tokens"));
        required.put("shopcentral_user_schema", List.of("user_profiles", "user_addresses"));
        required.put("shopcentral_product_schema", List.of(
                "brands", "categories", "products", "product_categories", "tags", "product_tags",
                "product_options", "product_option_values", "product_variants", "variant_option_values",
                "inventory", "inventory_reservations", "product_images"));
        required.put("shopcentral_cart_schema", List.of("carts", "cart_items"));
        required.put("shopcentral_order_schema", List.of(
                "orders", "order_addresses", "order_items", "order_status_history", "checkout_idempotency"));
        required.put("shopcentral_payment_schema", List.of(
                "payment_transactions", "refunds", "provider_webhook_events"));

        for (Map.Entry<String, List<String>> entry : required.entrySet()) {
            String placeholders = String.join(",", entry.getValue().stream().map(ignored -> "?").toList());
            String sql = "SELECT COUNT(*) FROM information_schema.tables "
                    + "WHERE table_schema = DATABASE() AND table_name IN (" + placeholders + ")";
            try (PreparedStatement statement = connections.get(entry.getKey()).prepareStatement(sql)) {
                for (int i = 0; i < entry.getValue().size(); i++) {
                    statement.setString(i + 1, entry.getValue().get(i));
                }
                try (ResultSet resultSet = statement.executeQuery()) {
                    resultSet.next();
                    if (resultSet.getInt(1) != entry.getValue().size()) {
                        throw new SQLException("Missing required migrated tables in " + entry.getKey()
                                + "; apply the six ShopCentral Flyway schemas first");
                    }
                }
            }
        }
    }

    private static Map<String, Integer> readAndValidateRoles(Connection connection) throws SQLException {
        Map<String, Integer> roleIds = new HashMap<>();
        Map<String, Boolean> assignability = new HashMap<>();
        String placeholders = String.join(",", FixtureData.ROLE_CODES.stream().map(ignored -> "?").toList());
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT id, role_code, is_assignable FROM roles WHERE role_code IN (" + placeholders + ")")) {
            for (int i = 0; i < FixtureData.ROLE_CODES.size(); i++) {
                statement.setString(i + 1, FixtureData.ROLE_CODES.get(i));
            }
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    String code = resultSet.getString("role_code");
                    roleIds.put(code, resultSet.getInt("id"));
                    assignability.put(code, resultSet.getBoolean("is_assignable"));
                }
            }
        }
        if (roleIds.size() != FixtureData.ROLE_CODES.size()) {
            throw new SQLException("Expected all ten V1/V2 ShopCentral roles before loading local fixtures");
        }
        for (int i = 0; i < FixtureData.ROLE_CODES.size(); i++) {
            String code = FixtureData.ROLE_CODES.get(i);
            boolean shouldBeAssignable = i < 2;
            if (assignability.get(code) != shouldBeAssignable) {
                throw new SQLException("Unexpected is_assignable value for " + code
                        + "; the sample loader does not change role policy");
            }
        }
        return roleIds;
    }

    private static boolean isCompleteOrEmpty(Map<String, Connection> connections) throws SQLException {
        List<Scope> scopes = scopes();
        boolean foundRows = false;
        boolean complete = true;
        List<String> partial = new ArrayList<>();
        for (Scope scope : scopes) {
            long count = scope.count(connections.get(scope.schema()));
            foundRows |= count > 0;
            if (count != scope.expected()) {
                complete = false;
                partial.add(scope.name() + "=" + count + "/" + scope.expected());
            }
        }
        if (!foundRows) {
            return false;
        }
        if (!complete) {
            throw new SQLException("Partial or conflicting sample fixtures detected; no rows were changed. "
                    + "Resolve the listed local fixture conflicts manually before rerunning: "
                    + String.join(", ", partial));
        }
        return true;
    }

    private static List<Scope> scopes() {
        List<Scope> scopes = new ArrayList<>();
        String auth = "shopcentral_auth_schema";
        String users = "shopcentral_user_schema";
        String product = "shopcentral_product_schema";
        String cart = "shopcentral_cart_schema";
        String order = "shopcentral_order_schema";
        String payment = "shopcentral_payment_schema";

        scopes.add(range("accounts", auth, "users", "id",
                FixtureData.USER_BASE, FixtureData.USER_BASE + FixtureData.ACCOUNT_COUNT - 1, 30));
        scopes.add(prefix("account emails", auth, "users", "email_normalized",
                "sample.%@example.test", 30));
        scopes.add(range("role assignments", auth, "user_roles", "user_id",
                FixtureData.USER_BASE, FixtureData.USER_BASE + 29, 30));
        scopes.add(range("role audit", auth, "user_role_audit", "id",
                FixtureData.ROLE_AUDIT_BASE, FixtureData.ROLE_AUDIT_BASE + 29, 30));
        scopes.add(range("role audit by subject", auth, "user_role_audit", "subject_user_id",
                FixtureData.USER_BASE, FixtureData.USER_BASE + 29, 30));

        scopes.add(range("profiles", users, "user_profiles", "user_id",
                FixtureData.USER_BASE, FixtureData.USER_BASE + 29, 30));
        scopes.add(range("addresses", users, "user_addresses", "id",
                FixtureData.ADDRESS_BASE, FixtureData.ADDRESS_BASE + 59, 60));
        scopes.add(range("addresses by account", users, "user_addresses", "user_id",
                FixtureData.USER_BASE, FixtureData.USER_BASE + 29, 60));

        scopes.add(range("brands", product, "brands", "id", FixtureData.BRAND_BASE,
                FixtureData.BRAND_BASE + 19, 20));
        scopes.add(prefix("brand slugs", product, "brands", "slug", "sample-brand-%", 20));
        scopes.add(range("categories", product, "categories", "id", FixtureData.CATEGORY_BASE,
                FixtureData.CATEGORY_BASE + 19, 20));
        scopes.add(prefix("category slugs", product, "categories", "slug", "sample-category-%", 20));
        scopes.add(range("products", product, "products", "id", FixtureData.PRODUCT_BASE,
                FixtureData.PRODUCT_BASE + 9_999, 10_000));
        scopes.add(prefix("product slugs", product, "products", "slug", "sample-product-%", 10_000));
        scopes.add(range("product category links", product, "product_categories", "product_id",
                FixtureData.PRODUCT_BASE, FixtureData.PRODUCT_BASE + 9_999, 10_000));
        scopes.add(range("tags", product, "tags", "id", FixtureData.TAG_BASE,
                FixtureData.TAG_BASE + 9, 10));
        scopes.add(prefix("tag slugs", product, "tags", "slug", "sample-tag-%", 10));
        scopes.add(range("product tag links", product, "product_tags", "product_id",
                FixtureData.PRODUCT_BASE, FixtureData.PRODUCT_BASE + 9_999, 20_000));
        scopes.add(range("product options", product, "product_options", "id", FixtureData.OPTION_BASE,
                FixtureData.OPTION_BASE + 9_999, 10_000));
        scopes.add(range("product options by product", product, "product_options", "product_id",
                FixtureData.PRODUCT_BASE, FixtureData.PRODUCT_BASE + 9_999, 10_000));
        scopes.add(range("option values", product, "product_option_values", "id", FixtureData.OPTION_VALUE_BASE,
                FixtureData.OPTION_VALUE_BASE + 29_999, 30_000));
        scopes.add(range("option values by option", product, "product_option_values", "option_id",
                FixtureData.OPTION_BASE, FixtureData.OPTION_BASE + 9_999, 30_000));
        scopes.add(range("variants", product, "product_variants", "id", FixtureData.VARIANT_BASE,
                FixtureData.VARIANT_BASE + 29_999, 30_000));
        scopes.add(range("variants by product", product, "product_variants", "product_id",
                FixtureData.PRODUCT_BASE, FixtureData.PRODUCT_BASE + 9_999, 30_000));
        scopes.add(prefix("variant SKUs", product, "product_variants", "sku", "SCP-SAMPLE-%", 30_000));
        scopes.add(range("variant option links", product, "variant_option_values", "variant_id",
                FixtureData.VARIANT_BASE, FixtureData.VARIANT_BASE + 29_999, 30_000));
        scopes.add(range("inventory", product, "inventory", "variant_id",
                FixtureData.VARIANT_BASE, FixtureData.VARIANT_BASE + 29_999, 30_000));
        scopes.add(range("product images", product, "product_images", "id", FixtureData.IMAGE_BASE,
                FixtureData.IMAGE_BASE + 9_999, 10_000));
        scopes.add(range("product images by product", product, "product_images", "product_id",
                FixtureData.PRODUCT_BASE, FixtureData.PRODUCT_BASE + 9_999, 10_000));

        scopes.add(range("carts", cart, "carts", "id", FixtureData.CART_BASE,
                FixtureData.CART_BASE + 29, 30));
        scopes.add(range("carts by account", cart, "carts", "user_id",
                FixtureData.USER_BASE, FixtureData.USER_BASE + 29, 30));
        scopes.add(range("cart items", cart, "cart_items", "cart_id", FixtureData.CART_BASE,
                FixtureData.CART_BASE + 29, 60));

        scopes.add(range("orders", order, "orders", "id", FixtureData.ORDER_BASE,
                FixtureData.ORDER_BASE + 19, 20));
        scopes.add(prefix("order numbers", order, "orders", "order_number", "SAMPLE-ORD-%", 20));
        scopes.add(range("order addresses", order, "order_addresses", "order_id",
                FixtureData.ORDER_BASE, FixtureData.ORDER_BASE + 19, 40));
        scopes.add(range("order items", order, "order_items", "id", FixtureData.ORDER_ITEM_BASE,
                FixtureData.ORDER_ITEM_BASE + 19, 20));
        scopes.add(range("order items by order", order, "order_items", "order_id",
                FixtureData.ORDER_BASE, FixtureData.ORDER_BASE + 19, 20));
        scopes.add(range("order status history", order, "order_status_history", "id",
                FixtureData.ORDER_HISTORY_BASE, FixtureData.ORDER_HISTORY_BASE + 53, FixtureData.HISTORY_COUNT));
        scopes.add(range("order history by order", order, "order_status_history", "order_id",
                FixtureData.ORDER_BASE, FixtureData.ORDER_BASE + 19, FixtureData.HISTORY_COUNT));
        scopes.add(range("checkout idempotency records", order, "checkout_idempotency", "id",
                FixtureData.CHECKOUT_KEY_BASE, FixtureData.CHECKOUT_KEY_BASE + 19, 20));
        scopes.add(range("checkout idempotency by account", order, "checkout_idempotency", "user_id",
                FixtureData.USER_BASE, FixtureData.USER_BASE + 19, 20));
        scopes.add(prefix("checkout idempotency keys", order, "checkout_idempotency", "idempotency_key",
                "sample-checkout-%", 20));

        scopes.add(range("payment transactions", payment, "payment_transactions", "id",
                FixtureData.PAYMENT_BASE, FixtureData.PAYMENT_BASE + 19, 20));
        scopes.add(range("payment transactions by order", payment, "payment_transactions", "order_id",
                FixtureData.ORDER_BASE, FixtureData.ORDER_BASE + 19, 20));
        scopes.add(prefix("payment idempotency keys", payment, "payment_transactions", "idempotency_key",
                "sample-payment-%", 20));
        scopes.add(range("refunds", payment, "refunds", "id", FixtureData.REFUND_BASE,
                FixtureData.REFUND_BASE + 3, 4));
        scopes.add(new Scope("refunds by sample payment", payment,
                "SELECT COUNT(*) FROM refunds WHERE payment_transaction_id IN (?, ?, ?, ?)",
                List.of(FixtureData.PAYMENT_BASE + 2, FixtureData.PAYMENT_BASE + 3,
                        FixtureData.PAYMENT_BASE + 4, FixtureData.PAYMENT_BASE + 8),
                4));
        scopes.add(prefix("refund idempotency keys", payment, "refunds", "idempotency_key",
                "sample-refund-%", 4));
        scopes.add(range("webhook events", payment, "provider_webhook_events", "id",
                FixtureData.WEBHOOK_BASE, FixtureData.WEBHOOK_BASE + 19, 20));
        scopes.add(prefix("provider webhook identifiers", payment, "provider_webhook_events",
                "provider_event_id", "sample-event-%", 20));
        return scopes;
    }

    private static Scope range(
            String name, String schema, String table, String column, long low, long high, long expected) {
        return new Scope(name, schema, "SELECT COUNT(*) FROM " + table + " WHERE " + column + " BETWEEN ? AND ?",
                List.of(low, high), expected);
    }

    private static Scope prefix(
            String name, String schema, String table, String column, String pattern, long expected) {
        return new Scope(name, schema, "SELECT COUNT(*) FROM " + table + " WHERE " + column + " LIKE ?",
                List.of(pattern), expected);
    }

    private static void verifyCompleteFixtureIdentities(Map<String, Connection> connections) throws SQLException {
        Connection auth = connections.get("shopcentral_auth_schema");
        verifyExistingAccountAssignments(auth);
        Connection product = connections.get("shopcentral_product_schema");
        verifySequentialIdentity(product, "brands", "id", FixtureData.BRAND_BASE, 20, "slug",
                offset -> "sample-brand-" + FixtureData.paddedNumber(2, offset + 1));
        verifySequentialIdentity(product, "categories", "id", FixtureData.CATEGORY_BASE, 20, "slug",
                offset -> "sample-category-" + FixtureData.paddedNumber(2, offset + 1));
        verifySequentialIdentity(product, "products", "id", FixtureData.PRODUCT_BASE,
                FixtureData.PRODUCT_COUNT, "slug", offset -> FixtureData.productSlug(Math.toIntExact(offset)));
        verifySequentialIdentity(product, "tags", "id", FixtureData.TAG_BASE, 10, "slug",
                offset -> "sample-tag-" + FixtureData.paddedNumber(2, offset + 1));
        verifySequentialIdentity(product, "product_variants", "id", FixtureData.VARIANT_BASE,
                FixtureData.PRODUCT_COUNT * FixtureData.VARIANTS_PER_PRODUCT, "sku",
                offset -> FixtureData.variantSku(
                        Math.toIntExact(offset / FixtureData.VARIANTS_PER_PRODUCT),
                        Math.toIntExact(offset % FixtureData.VARIANTS_PER_PRODUCT)));

        Connection order = connections.get("shopcentral_order_schema");
        verifySequentialIdentity(order, "orders", "id", FixtureData.ORDER_BASE,
                FixtureData.ORDER_COUNT, "order_number",
                offset -> "SAMPLE-ORD-" + FixtureData.paddedNumber(5, offset + 1));
        Connection payment = connections.get("shopcentral_payment_schema");
        verifySequentialIdentity(payment, "payment_transactions", "id", FixtureData.PAYMENT_BASE,
                FixtureData.ORDER_COUNT, "idempotency_key",
                offset -> "sample-payment-" + FixtureData.paddedNumber(5, offset + 1));
        verifySequentialIdentity(payment, "refunds", "id", FixtureData.REFUND_BASE,
                FixtureData.REFUND_COUNT, "idempotency_key",
                offset -> "sample-refund-" + FixtureData.paddedNumber(5, offset + 1));
        verifySequentialIdentity(payment, "provider_webhook_events", "id", FixtureData.WEBHOOK_BASE,
                FixtureData.ORDER_COUNT, "provider_event_id",
                offset -> "sample-event-" + FixtureData.paddedNumber(5, offset + 1));
    }

    private static void verifySequentialIdentity(
            Connection connection,
            String table,
            String idColumn,
            long firstId,
            int expectedRows,
            String identityColumn,
            LongFunction<String> expectedIdentity) throws SQLException {
        String sql = "SELECT " + idColumn + ", " + identityColumn + " FROM " + table
                + " WHERE " + idColumn + " BETWEEN ? AND ? ORDER BY " + idColumn;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, firstId);
            statement.setLong(2, firstId + expectedRows - 1);
            try (ResultSet resultSet = statement.executeQuery()) {
                for (int offset = 0; offset < expectedRows; offset++) {
                    if (!resultSet.next()
                            || resultSet.getLong(1) != firstId + offset
                            || !expectedIdentity.apply(offset).equals(resultSet.getString(2))) {
                        throw new SQLException("Conflicting sample identities in " + table
                                + "; no rows were changed");
                    }
                }
                if (resultSet.next()) {
                    throw new SQLException("Unexpected extra sample identities in " + table
                            + "; no rows were changed");
                }
            }
        }
    }

    private static void verifyExistingAccountAssignments(Connection connection) throws SQLException {
        Map<Long, String> expected = new HashMap<>();
        for (int roleIndex = 0; roleIndex < FixtureData.ROLE_CODES.size(); roleIndex++) {
            for (int account = 0; account < 3; account++) {
                expected.put(FixtureData.accountId(roleIndex, account),
                        FixtureData.ROLE_CODES.get(roleIndex));
            }
        }
        Map<Long, String> actual = new HashMap<>();
        String sql = "SELECT ur.user_id, r.role_code FROM user_roles ur "
                + "JOIN roles r ON r.id = ur.role_id WHERE ur.user_id BETWEEN ? AND ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, FixtureData.USER_BASE);
            statement.setLong(2, FixtureData.USER_BASE + 29);
            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    actual.put(resultSet.getLong(1), resultSet.getString(2));
                }
            }
        }
        if (!expected.equals(actual)) {
            throw new SQLException("Existing sample accounts have conflicting role assignments; no rows were changed");
        }
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT id, email_normalized, password_hash, account_status FROM users WHERE id BETWEEN ? AND ?")) {
            statement.setLong(1, FixtureData.USER_BASE);
            statement.setLong(2, FixtureData.USER_BASE + 29);
            try (ResultSet resultSet = statement.executeQuery()) {
                Map<Long, String[]> accounts = new HashMap<>();
                while (resultSet.next()) {
                    accounts.put(resultSet.getLong(1),
                            new String[]{resultSet.getString(2), resultSet.getString(3), resultSet.getString(4)});
                }
                for (int roleIndex = 0; roleIndex < FixtureData.ROLE_CODES.size(); roleIndex++) {
                    String roleName = FixtureData.ROLE_CODES.get(roleIndex)
                            .substring("ROLE_".length()).toLowerCase(java.util.Locale.ROOT).replace('_', '-');
                    for (int account = 0; account < 3; account++) {
                        String expectedEmail = "sample." + roleName + "-" + FixtureData.paddedNumber(2, account + 1)
                                + "@example.test";
                        String[] accountRow = accounts.get(FixtureData.accountId(roleIndex, account));
                        if (accountRow == null
                                || !expectedEmail.equals(accountRow[0])
                                || !FixtureData.TEST_PASSWORD_HASH.equals(accountRow[1])
                                || !"ACTIVE".equals(accountRow[2])) {
                            throw new SQLException("Existing sample account identity conflicts; no rows were changed");
                        }
                    }
                }
            }
        }
    }

    private static void seedAuth(Connection connection, Map<String, Integer> roleIds) throws SQLException {
        List<Object[]> accounts = new ArrayList<>();
        List<Object[]> assignments = new ArrayList<>();
        List<Object[]> audits = new ArrayList<>();
        int auditIndex = 0;
        for (int roleIndex = 0; roleIndex < FixtureData.ROLE_CODES.size(); roleIndex++) {
            String role = FixtureData.ROLE_CODES.get(roleIndex);
            int roleId = roleIds.get(role);
            for (int account = 0; account < 3; account++) {
                long userId = FixtureData.accountId(roleIndex, account);
                String roleName = role.substring("ROLE_".length()).toLowerCase(java.util.Locale.ROOT).replace('_', '-');
                String email = "sample." + roleName + "-" + FixtureData.paddedNumber(2, account + 1) + "@example.test";
                accounts.add(new Object[]{
                        userId, email, email, FixtureData.TEST_PASSWORD_HASH, "ACTIVE", timestamp(0), timestamp(0)});
                assignments.add(new Object[]{userId, roleId, null, timestamp(0), null});
                audits.add(new Object[]{
                        FixtureData.ROLE_AUDIT_BASE + auditIndex++,
                        userId,
                        null,
                        roleId,
                        "GRANTED",
                        "Local sample-data bootstrap fixture; not a production assignment",
                        timestamp(0)});
            }
        }
        insertBatch(connection,
                "INSERT INTO users (id, email, email_normalized, password_hash, account_status, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?)",
                accounts);
        insertBatch(connection,
                "INSERT INTO user_roles (user_id, role_id, assigned_by_user_id, assigned_at, expires_at) "
                        + "VALUES (?, ?, ?, ?, ?)",
                assignments);
        insertBatch(connection,
                "INSERT INTO user_role_audit (id, subject_user_id, actor_user_id, role_id, event_action, reason, occurred_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?)",
                audits);
    }

    private static void seedUsers(Connection connection) throws SQLException {
        List<Object[]> profiles = new ArrayList<>();
        List<Object[]> addresses = new ArrayList<>();
        for (int roleIndex = 0; roleIndex < FixtureData.ROLE_CODES.size(); roleIndex++) {
            String roleName = FixtureData.ROLE_CODES.get(roleIndex)
                    .substring("ROLE_".length()).toLowerCase(java.util.Locale.ROOT).replace('_', '-');
            for (int account = 0; account < 3; account++) {
                int ordinal = roleIndex * 3 + account;
                long userId = FixtureData.accountId(roleIndex, account);
                String lastName = roleName.replace("-", "") + FixtureData.paddedNumber(2, account + 1);
                String fullName = "Sample " + lastName;
                profiles.add(new Object[]{
                        userId, "Sample", lastName, phone(ordinal), Date.valueOf(LocalDate.of(1980, 1, 1).plusDays(ordinal)),
                        timestamp(0), timestamp(0)});
                for (int addressIndex = 0; addressIndex < 2; addressIndex++) {
                    long addressId = FixtureData.ADDRESS_BASE + (long) ordinal * 2 + addressIndex;
                    String type = addressIndex == 0 ? "SHIPPING" : "BILLING";
                    addresses.add(new Object[]{
                            addressId, userId, type, fullName, phone(ordinal),
                            (addressIndex == 0 ? "100" : "200") + " Sample Street",
                            addressIndex == 0 ? null : "Suite " + (ordinal + 1),
                            "Sampletown", "CA", FixtureData.paddedNumber(5, 90000 + ordinal),
                            "US", true, timestamp(0), timestamp(0)});
                }
            }
        }
        insertBatch(connection,
                "INSERT INTO user_profiles (user_id, first_name, last_name, phone_e164, date_of_birth, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?)",
                profiles);
        insertBatch(connection,
                "INSERT INTO user_addresses (id, user_id, address_type, recipient_name, phone_e164, address_line_1, "
                        + "address_line_2, locality, administrative_area, postal_code, country_code, is_default, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                addresses);
    }

    private static void seedProducts(Connection connection) throws SQLException {
        List<Object[]> brands = new ArrayList<>();
        List<Object[]> categories = new ArrayList<>();
        List<Object[]> products = new ArrayList<>();
        List<Object[]> productCategories = new ArrayList<>();
        List<Object[]> tags = new ArrayList<>();
        List<Object[]> productTags = new ArrayList<>();
        List<Object[]> options = new ArrayList<>();
        List<Object[]> optionValues = new ArrayList<>();
        List<Object[]> variants = new ArrayList<>();
        List<Object[]> variantValues = new ArrayList<>();
        List<Object[]> inventory = new ArrayList<>();
        List<Object[]> images = new ArrayList<>();

        for (int i = 0; i < 20; i++) {
            brands.add(new Object[]{FixtureData.BRAND_BASE + i, "Sample Brand " + FixtureData.paddedNumber(2, i + 1),
                    "sample-brand-" + FixtureData.paddedNumber(2, i + 1), timestamp(0), timestamp(0)});
            categories.add(new Object[]{FixtureData.CATEGORY_BASE + i, null,
                    "Sample Category " + FixtureData.paddedNumber(2, i + 1),
                    "sample-category-" + FixtureData.paddedNumber(2, i + 1),
                    "Synthetic local fixture category " + (i + 1), true, i, timestamp(0), timestamp(0)});
        }
        for (int i = 0; i < 10; i++) {
            tags.add(new Object[]{FixtureData.TAG_BASE + i, "Sample Tag " + FixtureData.paddedNumber(2, i + 1),
                    "sample-tag-" + FixtureData.paddedNumber(2, i + 1)});
        }
        for (int i = 0; i < FixtureData.PRODUCT_COUNT; i++) {
            long productId = FixtureData.PRODUCT_BASE + i;
            long optionId = FixtureData.OPTION_BASE + i;
            products.add(new Object[]{
                    productId, FixtureData.BRAND_BASE + i % 20, FixtureData.productName(i),
                    FixtureData.productSlug(i), "Synthetic sample product " + (i + 1),
                    "ACTIVE", timestamp(0), timestamp(0)});
            productCategories.add(new Object[]{productId, FixtureData.CATEGORY_BASE + i % 20, true, timestamp(0)});
            productTags.add(new Object[]{productId, FixtureData.TAG_BASE + i % 10});
            productTags.add(new Object[]{productId, FixtureData.TAG_BASE + (i + 1) % 10});
            options.add(new Object[]{optionId, productId, "Size", 0});
            for (int value = 0; value < FixtureData.VARIANTS_PER_PRODUCT; value++) {
                long optionValueId = FixtureData.optionValueId(i, value);
                long variantId = FixtureData.variantId(i, value);
                optionValues.add(new Object[]{optionValueId, optionId, OPTION_VALUES[value], value});
                variants.add(new Object[]{
                        variantId, productId, FixtureData.variantSku(i, value),
                        1299L + (i % 100) * 25L + value * 100L, "USD", true, timestamp(0), timestamp(0)});
                variantValues.add(new Object[]{productId, variantId, optionId, optionValueId});
                inventory.add(new Object[]{variantId, 20 + i % 25, 0, 5, 1L, timestamp(0)});
            }
            images.add(new Object[]{
                    FixtureData.IMAGE_BASE + i, productId, null,
                    "https://example.test/sample/products/" + productId + ".jpg",
                    FixtureData.productName(i) + " product image", 0, timestamp(0)});
        }

        insertBatch(connection, "INSERT INTO brands (id, name, slug, created_at, updated_at) VALUES (?, ?, ?, ?, ?)", brands);
        insertBatch(connection,
                "INSERT INTO categories (id, parent_id, name, slug, description, is_active, sort_order, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                categories);
        insertBatch(connection,
                "INSERT INTO tags (id, name, slug) VALUES (?, ?, ?)", tags);
        insertBatch(connection,
                "INSERT INTO products (id, brand_id, name, slug, description, product_status, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                products);
        insertBatch(connection,
                "INSERT INTO product_categories (product_id, category_id, is_primary, assigned_at) VALUES (?, ?, ?, ?)",
                productCategories);
        insertBatch(connection, "INSERT INTO product_tags (product_id, tag_id) VALUES (?, ?)", productTags);
        insertBatch(connection,
                "INSERT INTO product_options (id, product_id, option_name, display_order) VALUES (?, ?, ?, ?)",
                options);
        insertBatch(connection,
                "INSERT INTO product_option_values (id, option_id, option_value, display_order) VALUES (?, ?, ?, ?)",
                optionValues);
        insertBatch(connection,
                "INSERT INTO product_variants (id, product_id, sku, unit_price_minor, currency_code, is_active, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                variants);
        insertBatch(connection,
                "INSERT INTO variant_option_values (product_id, variant_id, option_id, option_value_id) VALUES (?, ?, ?, ?)",
                variantValues);
        insertBatch(connection,
                "INSERT INTO inventory (variant_id, on_hand_quantity, reserved_quantity, low_stock_threshold, row_version, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?)",
                inventory);
        insertBatch(connection,
                "INSERT INTO product_images (id, product_id, variant_id, image_url, alt_text, display_order, created_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?)",
                images);
    }

    private static void seedCarts(Connection connection) throws SQLException {
        List<Object[]> carts = new ArrayList<>();
        List<Object[]> items = new ArrayList<>();
        for (int i = 0; i < FixtureData.ACCOUNT_COUNT; i++) {
            long cartId = FixtureData.CART_BASE + i;
            carts.add(new Object[]{cartId, FixtureData.USER_BASE + i, "ACTIVE", "USD",
                    timestamp(365), timestamp(0), timestamp(0)});
            int productIndex = i * 17;
            items.add(new Object[]{FixtureData.CART_ITEM_BASE + i * 2, cartId,
                    FixtureData.variantId(productIndex, 0), 1 + i % 3, timestamp(0), timestamp(0)});
            items.add(new Object[]{FixtureData.CART_ITEM_BASE + i * 2 + 1, cartId,
                    FixtureData.variantId(productIndex + 1, 2), 1 + (i + 1) % 3, timestamp(0), timestamp(0)});
        }
        insertBatch(connection,
                "INSERT INTO carts (id, user_id, cart_status, currency_code, expires_at, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?)",
                carts);
        insertBatch(connection,
                "INSERT INTO cart_items (id, cart_id, product_variant_id, quantity, added_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?)",
                items);
    }

    private static void seedOrders(Connection connection) throws SQLException {
        List<Object[]> orders = new ArrayList<>();
        List<Object[]> addresses = new ArrayList<>();
        List<Object[]> items = new ArrayList<>();
        List<Object[]> histories = new ArrayList<>();
        List<Object[]> idempotency = new ArrayList<>();
        long historyId = FixtureData.ORDER_HISTORY_BASE;
        for (int i = 0; i < FixtureData.ORDER_COUNT; i++) {
            String status = STATES.get(i % STATES.size());
            long orderId = FixtureData.ORDER_BASE + i;
            long userId = FixtureData.USER_BASE + i;
            int productIndex = (i * 37 + 5) % FixtureData.PRODUCT_COUNT;
            int valueIndex = i % FixtureData.VARIANTS_PER_PRODUCT;
            long variantId = FixtureData.variantId(productIndex, valueIndex);
            int quantity = 1 + i % 3;
            long unitPrice = 1299L + (productIndex % 100) * 25L + valueIndex * 100L;
            long subtotal = quantity * unitPrice;
            long discount = i % 4 == 0 ? 100L : 0L;
            long tax = (subtotal - discount) / 10;
            long shipping = i % 2 == 0 ? 0L : 799L;
            long lineTotal = subtotal - discount + tax;
            long orderTotal = lineTotal + shipping;
            String orderNumber = "SAMPLE-ORD-" + FixtureData.paddedNumber(5, i + 1);
            orders.add(new Object[]{
                    orderId, orderNumber, userId, status, "USD", subtotal, discount, tax, shipping, orderTotal,
                    timestamp(0), timestamp(0), "CANCELLED".equals(status) ? timestamp(0) : null});
            items.add(new Object[]{
                    FixtureData.ORDER_ITEM_BASE + i, orderId, FixtureData.PRODUCT_BASE + productIndex, variantId,
                    FixtureData.productName(productIndex), FixtureData.variantSku(productIndex, valueIndex),
                    quantity, unitPrice, discount, tax, lineTotal, timestamp(0)});
            addOrderAddress(addresses, orderId, "SHIPPING", i);
            addOrderAddress(addresses, orderId, "BILLING", i);

            List<String> path = statePath(status);
            String previous = null;
            for (String pathStatus : path) {
                histories.add(new Object[]{
                        historyId++, orderId, previous, pathStatus,
                        "PENDING".equals(pathStatus) ? null : FixtureData.accountId(1, 0),
                        "Synthetic local order lifecycle fixture", timestamp(0)});
                previous = pathStatus;
            }
            idempotency.add(new Object[]{
                    FixtureData.CHECKOUT_KEY_BASE + i,
                    userId,
                    "sample-checkout-" + FixtureData.paddedNumber(5, i + 1),
                    sha256("checkout:" + orderNumber),
                    orderId,
                    timestamp(0),
                    timestamp(365)});
        }
        insertBatch(connection,
                "INSERT INTO orders (id, order_number, user_id, order_status, currency_code, subtotal_minor, discount_minor, "
                        + "tax_minor, shipping_minor, total_minor, placed_at, updated_at, cancelled_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                orders);
        insertBatch(connection,
                "INSERT INTO order_addresses (order_id, address_type, recipient_name, phone_e164, address_line_1, "
                        + "address_line_2, locality, administrative_area, postal_code, country_code) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                addresses);
        insertBatch(connection,
                "INSERT INTO order_items (id, order_id, product_id, product_variant_id, product_name_snapshot, sku_snapshot, "
                        + "quantity, unit_price_minor, discount_minor, tax_minor, line_total_minor, created_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                items);
        insertBatch(connection,
                "INSERT INTO order_status_history (id, order_id, from_status, to_status, changed_by_user_id, reason, changed_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?)",
                histories);
        insertBatch(connection,
                "INSERT INTO checkout_idempotency (id, user_id, idempotency_key, request_hash, order_id, created_at, expires_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?)",
                idempotency);
    }

    private static void seedPayments(Connection connection) throws SQLException {
        List<Object[]> payments = new ArrayList<>();
        List<Object[]> refunds = new ArrayList<>();
        List<Object[]> webhooks = new ArrayList<>();
        for (int i = 0; i < FixtureData.ORDER_COUNT; i++) {
            String orderStatus = STATES.get(i % STATES.size());
            int productIndex = (i * 37 + 5) % FixtureData.PRODUCT_COUNT;
            int valueIndex = i % FixtureData.VARIANTS_PER_PRODUCT;
            int quantity = 1 + i % 3;
            long subtotal = quantity * (1299L + (productIndex % 100) * 25L + valueIndex * 100L);
            long discount = i % 4 == 0 ? 100L : 0L;
            long tax = (subtotal - discount) / 10;
            long shipping = i % 2 == 0 ? 0L : 799L;
            long amount = subtotal - discount + tax + shipping;
            String paymentStatus = switch (orderStatus) {
                case "PENDING" -> "PENDING";
                case "CONFIRMED" -> "AUTHORIZED";
                case "CANCELLED" -> "CANCELLED";
                default -> "CAPTURED";
            };
            if (i == 2) {
                paymentStatus = "PARTIALLY_REFUNDED";
            }
            payments.add(new Object[]{
                    FixtureData.PAYMENT_BASE + i, FixtureData.ORDER_BASE + i, "MOCK",
                    "sample-provider-payment-" + FixtureData.paddedNumber(5, i + 1),
                    "sample-payment-" + FixtureData.paddedNumber(5, i + 1),
                    amount, "USD", paymentStatus,
                    "CANCELLED".equals(paymentStatus) ? "LOCAL_FIXTURE_CANCELLED" : null,
                    timestamp(0), timestamp(0)});
            if (i == 2 || i == 3 || i == 4 || i == 8) {
                int refundNumber = refunds.size() + 1;
                long refundAmount = Math.max(100, amount / 4);
                String refundStatus = switch (refundNumber) {
                    case 1 -> "SUCCEEDED";
                    case 2 -> "PENDING";
                    case 3 -> "FAILED";
                    default -> "CANCELLED";
                };
                refunds.add(new Object[]{
                        FixtureData.REFUND_BASE + refundNumber - 1,
                        FixtureData.PAYMENT_BASE + i,
                        "SUCCEEDED".equals(refundStatus) ? "sample-provider-refund-" + refundNumber : null,
                        "sample-refund-" + FixtureData.paddedNumber(5, refundNumber),
                        refundAmount, refundStatus,
                        "Synthetic local refund lifecycle fixture",
                        "SUCCEEDED".equals(refundStatus) ? timestamp(0) : null,
                        timestamp(0)});
            }
            String webhookStatus = switch (i % 4) {
                case 0 -> "RECEIVED";
                case 1 -> "PROCESSED";
                case 2 -> "FAILED";
                default -> "IGNORED";
            };
            webhooks.add(new Object[]{
                    FixtureData.WEBHOOK_BASE + i, "MOCK",
                    "sample-event-" + FixtureData.paddedNumber(5, i + 1),
                    "payment.status.changed", webhookStatus, timestamp(0),
                    "PROCESSED".equals(webhookStatus) ? timestamp(0) : null});
        }
        insertBatch(connection,
                "INSERT INTO payment_transactions (id, order_id, provider_code, provider_transaction_id, idempotency_key, "
                        + "amount_minor, currency_code, transaction_status, failure_code, created_at, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                payments);
        insertBatch(connection,
                "INSERT INTO refunds (id, payment_transaction_id, provider_refund_id, idempotency_key, amount_minor, "
                        + "refund_status, reason, processed_at, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                refunds);
        insertBatch(connection,
                "INSERT INTO provider_webhook_events (id, provider_code, provider_event_id, event_type, processing_status, "
                        + "received_at, processed_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
                webhooks);
    }

    private static void addOrderAddress(List<Object[]> rows, long orderId, String type, int accountIndex) {
        rows.add(new Object[]{
                orderId, type, "Sample Order Recipient " + (accountIndex + 1), phone(accountIndex),
                "100 Sample Street", null, "Sampletown", "CA",
                FixtureData.paddedNumber(5, 90000 + accountIndex), "US"});
    }

    private static List<String> statePath(String status) {
        return switch (status) {
            case "PENDING" -> List.of("PENDING");
            case "CONFIRMED" -> List.of("PENDING", "CONFIRMED");
            case "PAID" -> List.of("PENDING", "CONFIRMED", "PAID");
            case "SHIPPED" -> List.of("PENDING", "CONFIRMED", "PAID", "SHIPPED");
            case "DELIVERED" -> List.of("PENDING", "CONFIRMED", "PAID", "SHIPPED", "DELIVERED");
            case "CANCELLED" -> List.of("PENDING", "CANCELLED");
            default -> throw new IllegalArgumentException("Unknown order status " + status);
        };
    }

    private static void insertBatch(Connection connection, String sql, List<Object[]> rows) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            int batchSize = 0;
            for (Object[] row : rows) {
                for (int i = 0; i < row.length; i++) {
                    statement.setObject(i + 1, row[i]);
                }
                statement.addBatch();
                if (++batchSize == BATCH_SIZE) {
                    statement.executeBatch();
                    batchSize = 0;
                }
            }
            if (batchSize > 0) {
                statement.executeBatch();
            }
        }
    }

    private static Timestamp timestamp(int daysFromFixture) {
        return Timestamp.valueOf(FIXTURE_TIME.plusDays(daysFromFixture));
    }

    private static String phone(int ordinal) {
        return "+1415555" + FixtureData.paddedNumber(4, ordinal);
    }

    private static byte[] sha256(String text) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is required by the Java runtime", exception);
        }
    }

    private static void rollbackQuietly(Connection connection) {
        try {
            connection.rollback();
        } catch (SQLException ignored) {
            // Best-effort rollback; preserve the primary failure.
        }
    }

    private record Scope(String name, String schema, String sql, List<Object> parameters, long expected) {
        private long count(Connection connection) throws SQLException {
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                for (int i = 0; i < parameters.size(); i++) {
                    statement.setObject(i + 1, parameters.get(i));
                }
                try (ResultSet resultSet = statement.executeQuery()) {
                    resultSet.next();
                    return resultSet.getLong(1);
                }
            }
        }
    }
}
