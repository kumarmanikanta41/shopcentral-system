package com.shopcentral.sampledata;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

class SampleDataLoaderTest {

    @Test
    void acceptsOnlyLoopbackMysqlEndpointsWithoutDatabasePaths() {
        assertEquals("jdbc:mysql://localhost:3306/shopcentral_auth_schema",
                JdbcEndpoint.parse("jdbc:mysql://localhost:3306/").urlForSchema("shopcentral_auth_schema"));
        assertEquals("jdbc:mysql://127.0.0.1:3307/shopcentral_payment_schema",
                JdbcEndpoint.parse("jdbc:mysql://127.0.0.1:3307/").urlForSchema("shopcentral_payment_schema"));
        assertEquals("jdbc:mysql://[::1]:3306/shopcentral_user_schema",
                JdbcEndpoint.parse("jdbc:mysql://[::1]:3306/").urlForSchema("shopcentral_user_schema"));

        assertThrows(IllegalArgumentException.class,
                () -> JdbcEndpoint.parse("jdbc:mysql://db.example.test:3306/"));
        assertThrows(IllegalArgumentException.class,
                () -> JdbcEndpoint.parse("jdbc:mysql://localhost:3306/shopcentral_auth_schema"));
        assertThrows(IllegalArgumentException.class,
                () -> JdbcEndpoint.parse("jdbc:mysql://localhost:3306/?socketFactory=com.example.RemoteSocket"));
        assertThrows(IllegalArgumentException.class,
                () -> JdbcEndpoint.parse("jdbc:mysql://localhost:3306/").urlForSchema("other_schema"));
    }

    @Test
    void fixtureCatalogHasThreeAccountsPerRoleAndExpectedSchemaTotals() {
        assertEquals(10, FixtureData.ROLE_CODES.size());
        assertEquals(30, FixtureData.ACCOUNT_COUNT);
        assertEquals(10_000, FixtureData.PRODUCT_COUNT);
        assertEquals(List.of(90, 90, 180_050, 90, 154, 44), FixtureData.expectedSchemaRows());
        assertEquals(180_518,
                FixtureData.expectedSchemaRows().stream().mapToInt(Integer::intValue).sum());
        assertEquals(FixtureData.VARIANT_BASE + 29_999, FixtureData.variantId(9_999, 2));
        assertEquals(FixtureData.OPTION_VALUE_BASE + 29_999, FixtureData.optionValueId(9_999, 2));
        assertFalse(FixtureData.ROLE_CODES.contains("ROLE_PLATFORM_OPERATOR"));
    }

    @Test
    void documentedFixturePasswordUsesBcrypt() {
        assertTrue(FixtureData.TEST_PASSWORD_HASH.startsWith("$2a$10$"));
        assertTrue(new BCryptPasswordEncoder().matches(FixtureData.TEST_PASSWORD, FixtureData.TEST_PASSWORD_HASH));
        assertFalse(new BCryptPasswordEncoder().matches("not-the-fixture-password", FixtureData.TEST_PASSWORD_HASH));
    }

    @Test
    void argumentParserRejectsUnknownOptions() {
        Map<String, String> parsed = SampleDataLoaderApplication.parseArguments(new String[]{"--username=root"});
        assertEquals("root", parsed.get("username"));
        assertThrows(IllegalArgumentException.class,
                () -> SampleDataLoaderApplication.parseArguments(new String[]{"--drop-database=true"}));
        assertThrows(IllegalArgumentException.class,
                () -> SampleDataLoaderApplication.parseArguments(new String[]{"--password=secret"}));
    }
}
