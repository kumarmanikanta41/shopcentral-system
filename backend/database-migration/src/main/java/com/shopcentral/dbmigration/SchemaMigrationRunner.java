package com.shopcentral.dbmigration;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.regex.Pattern;

import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
public class SchemaMigrationRunner implements ApplicationRunner {

    private static final Pattern SCHEMA_NAME = Pattern.compile("[a-z][a-z0-9_]{0,63}");
    private static final List<String> REQUIRED_SCHEMAS = List.of(
            "shopcentral_auth_schema",
            "shopcentral_user_schema",
            "shopcentral_product_schema",
            "shopcentral_cart_schema",
            "shopcentral_order_schema",
            "shopcentral_payment_schema"
    );

    private final String url;
    private final String username;
    private final String password;
    private final List<String> schemas;

    public SchemaMigrationRunner(
            @Value("${shopcentral.migration.jdbc-url}") String url,
            @Value("${shopcentral.migration.username}") String username,
            @Value("${shopcentral.migration.password}") String password,
            @Value("${shopcentral.migration.schemas}") List<String> schemas) {
        this.url = url;
        this.username = username;
        this.password = password;
        this.schemas = List.copyOf(schemas);
        validateSchemas(this.schemas);
    }

    @Override
    public void run(ApplicationArguments args) throws SQLException {
        createSchemas();
        for (String schema : schemas) {
            String service = schema.substring(
                    "shopcentral_".length(),
                    schema.length() - "_schema".length());
            Flyway.configure()
                    .dataSource(url, username, password)
                    .schemas(schema)
                    .defaultSchema(schema)
                    .locations("classpath:db/migration/" + service)
                    .table("flyway_schema_history")
                    .cleanDisabled(true)
                    .validateMigrationNaming(true)
                    .load()
                    .migrate();
        }
    }

    private void createSchemas() throws SQLException {
        try (Connection connection = DriverManager.getConnection(url, username, password);
             Statement statement = connection.createStatement()) {
            for (String schema : schemas) {
                statement.execute("CREATE DATABASE IF NOT EXISTS `" + schema
                        + "` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
            }
        }
    }

    private static void validateSchemas(List<String> schemas) {
        if (!REQUIRED_SCHEMAS.equals(schemas)) {
            throw new IllegalArgumentException(
                    "shopcentral.migration.schemas must contain the six required schemas in the documented order");
        }
        if (schemas.stream().anyMatch(schema -> !SCHEMA_NAME.matcher(schema).matches())) {
            throw new IllegalArgumentException("Invalid schema name in shopcentral.migration.schemas");
        }
    }
}
