package com.shopcentral.sampledata;

import java.util.HashMap;
import java.util.Map;

public final class SampleDataLoaderApplication {

    private SampleDataLoaderApplication() {
    }

    public static void main(String[] args) throws Exception {
        Map<String, String> options = parseArguments(args);
        String jdbcUrl = option(options, "jdbc-url", "SAMPLE_DATA_JDBC_URL", "jdbc:mysql://localhost:3306/");
        String username = option(options, "username", "SAMPLE_DATA_DB_USERNAME", "root");
        String password = System.getenv("SAMPLE_DATA_DB_PASSWORD");
        if (password == null || password.isBlank()) {
            throw new IllegalArgumentException("Set SAMPLE_DATA_DB_PASSWORD in the process environment");
        }

        SampleDataLoader loader = new SampleDataLoader(JdbcEndpoint.parse(jdbcUrl), username, password);
        boolean inserted = loader.load();
        if (inserted) {
            System.out.println("Sample fixtures inserted.");
        } else {
            System.out.println("The complete sample fixture set already exists; no rows changed.");
        }
        for (int i = 0; i < FixtureData.SCHEMAS.size(); i++) {
            System.out.printf("%s: %d expected fixture rows%n",
                    FixtureData.SCHEMAS.get(i), FixtureData.expectedSchemaRows().get(i));
        }
        System.out.println("Overall expected fixture rows: 180518");
    }

    static Map<String, String> parseArguments(String[] args) {
        Map<String, String> options = new HashMap<>();
        for (int i = 0; i < args.length; i++) {
            String argument = args[i];
            if (!argument.startsWith("--")) {
                throw new IllegalArgumentException("Unknown argument: " + argument);
            }
            String option = argument.substring(2);
            int equals = option.indexOf('=');
            if (equals >= 0) {
                options.put(option.substring(0, equals), option.substring(equals + 1));
            } else {
                if (i + 1 >= args.length || args[i + 1].startsWith("--")) {
                    throw new IllegalArgumentException("Missing value for --" + option);
                }
                options.put(option, args[++i]);
            }
        }
        for (String key : options.keySet()) {
            if (!java.util.List.of("jdbc-url", "username").contains(key)) {
                throw new IllegalArgumentException("Unknown option: --" + key);
            }
        }
        return options;
    }

    private static String option(Map<String, String> options, String key, String environment, String fallback) {
        String value = options.get(key);
        if (value == null) {
            value = System.getenv(environment);
        }
        return value == null ? fallback : value;
    }
}
