package com.shopcentral.sampledata;

import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public record JdbcEndpoint(String host, int port, String query) {

    private static final Pattern URL_PATTERN = Pattern.compile(
            "^jdbc:mysql://(\\[[0-9a-fA-F:]+]|[A-Za-z0-9.-]+)(?::([0-9]{1,5}))?/(?:\\?(.*))?$");
    private static final List<String> ALLOWED_SCHEMAS = List.of(
            "shopcentral_auth_schema",
            "shopcentral_user_schema",
            "shopcentral_product_schema",
            "shopcentral_cart_schema",
            "shopcentral_order_schema",
            "shopcentral_payment_schema");
    private static final Set<String> ALLOWED_QUERY_OPTIONS = Set.of(
            "allowpublickeyretrieval", "cacheprepstmts", "characterencoding", "connectiontimezone",
            "connecttimeout", "prepstmtcachesize", "prepstmtcachesqlimit", "rewritebatchedstatements",
            "servertimezone", "sockettimeout", "sslmode", "tcpkeepalive", "usessl", "usecompression");

    public JdbcEndpoint {
        String normalizedHost = host.toLowerCase(Locale.ROOT);
        if (normalizedHost.startsWith("[") && normalizedHost.endsWith("]")) {
            normalizedHost = normalizedHost.substring(1, normalizedHost.length() - 1);
        }
        if (!List.of("localhost", "127.0.0.1", "::1").contains(normalizedHost)) {
            throw new IllegalArgumentException("Sample data may only connect to a loopback database host");
        }
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("Invalid MySQL port");
        }
    }

    public static JdbcEndpoint parse(String jdbcUrl) {
        Matcher matcher = URL_PATTERN.matcher(jdbcUrl == null ? "" : jdbcUrl);
        if (!matcher.matches()) {
            throw new IllegalArgumentException(
                    "JDBC URL must be a MySQL loopback endpoint with no database path, for example jdbc:mysql://localhost:3306/");
        }
        String host = matcher.group(1);
        int port = matcher.group(2) == null ? 3306 : Integer.parseInt(matcher.group(2));
        String query = matcher.group(3);
        if (query != null && query.isBlank()) {
            query = null;
        }
        if (query != null) {
            for (String parameter : query.split("&")) {
                String key = parameter.split("=", 2)[0].toLowerCase(Locale.ROOT);
                if (!ALLOWED_QUERY_OPTIONS.contains(key)) {
                    throw new IllegalArgumentException("Unsupported or unsafe JDBC URL option: " + key);
                }
            }
        }
        return new JdbcEndpoint(host, port, query);
    }

    public String urlForSchema(String schema) {
        if (!ALLOWED_SCHEMAS.contains(schema)) {
            throw new IllegalArgumentException("Refusing to target a database outside the six ShopCentral schemas");
        }
        String url = "jdbc:mysql://" + host + ":" + port + "/" + schema;
        return query == null ? url : url + "?" + query;
    }
}
