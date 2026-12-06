package com.shopcentral.sampledata;

import java.util.List;
import java.util.Locale;

public final class FixtureData {

    public static final String TEST_PASSWORD = "ShopCentral-Sample-Only-2026!";
    public static final String TEST_PASSWORD_HASH =
            "$2a$10$rlwRPj6akCn2uL4kw0T9QuDW0BrkndpVWP0ZbqDS4fDlOYT.dLLV.";
    public static final long USER_BASE = 8_000_001L;
    public static final long ADDRESS_BASE = 8_100_001L;
    public static final long ROLE_AUDIT_BASE = 8_200_001L;
    public static final long BRAND_BASE = 8_300_001L;
    public static final long CATEGORY_BASE = 8_400_001L;
    public static final long PRODUCT_BASE = 8_500_001L;
    public static final long TAG_BASE = 8_600_001L;
    public static final long OPTION_BASE = 8_700_001L;
    public static final long OPTION_VALUE_BASE = 8_800_001L;
    public static final long VARIANT_BASE = 8_900_001L;
    public static final long IMAGE_BASE = 9_000_001L;
    public static final long CART_BASE = 9_100_001L;
    public static final long CART_ITEM_BASE = 9_200_001L;
    public static final long ORDER_BASE = 9_300_001L;
    public static final long ORDER_ITEM_BASE = 9_400_001L;
    public static final long ORDER_HISTORY_BASE = 9_500_001L;
    public static final long CHECKOUT_KEY_BASE = 9_600_001L;
    public static final long PAYMENT_BASE = 9_700_001L;
    public static final long REFUND_BASE = 9_800_001L;
    public static final long WEBHOOK_BASE = 9_900_001L;
    public static final int PRODUCT_COUNT = 10_000;
    public static final int VARIANTS_PER_PRODUCT = 3;
    public static final int ACCOUNT_COUNT = 30;
    public static final int ORDER_COUNT = 20;
    public static final int HISTORY_COUNT = 54;
    public static final int REFUND_COUNT = 4;

    public static final List<String> ROLE_CODES = List.of(
            "ROLE_USER",
            "ROLE_ADMIN",
            "ROLE_CATALOG_MANAGER",
            "ROLE_INVENTORY_MANAGER",
            "ROLE_ORDER_MANAGER",
            "ROLE_CUSTOMER_SUPPORT",
            "ROLE_FINANCE",
            "ROLE_ANALYST_READ_ONLY",
            "ROLE_ACCESS_ADMIN",
            "ROLE_STORE_OWNER");

    public static final List<String> SCHEMAS = List.of(
            "shopcentral_auth_schema",
            "shopcentral_user_schema",
            "shopcentral_product_schema",
            "shopcentral_cart_schema",
            "shopcentral_order_schema",
            "shopcentral_payment_schema");

    private FixtureData() {
    }

    public static long variantId(int productIndex, int optionValueIndex) {
        return VARIANT_BASE + (long) productIndex * VARIANTS_PER_PRODUCT + optionValueIndex;
    }

    public static long optionValueId(int productIndex, int optionValueIndex) {
        return OPTION_VALUE_BASE + (long) productIndex * VARIANTS_PER_PRODUCT + optionValueIndex;
    }

    public static long accountId(int roleIndex, int accountInRole) {
        return USER_BASE + (long) roleIndex * 3 + accountInRole;
    }

    public static int expectedProductSchemaRows() {
        return 20 + 20 + PRODUCT_COUNT + PRODUCT_COUNT + 10 + PRODUCT_COUNT * 2
                + PRODUCT_COUNT + PRODUCT_COUNT * VARIANTS_PER_PRODUCT * 4 + PRODUCT_COUNT;
    }

    public static List<Integer> expectedSchemaRows() {
        return List.of(
                90,
                90,
                expectedProductSchemaRows(),
                90,
                154,
                44);
    }

    public static String productName(int productIndex) {
        return "Sample Product " + paddedNumber(5, productIndex + 1);
    }

    public static String productSlug(int productIndex) {
        return "sample-product-" + paddedNumber(5, productIndex + 1);
    }

    public static String variantSku(int productIndex, int optionValueIndex) {
        return "SCP-SAMPLE-" + paddedNumber(5, productIndex + 1)
                + "-" + new String[]{"S", "M", "L"}[optionValueIndex];
    }

    public static String paddedNumber(int width, long value) {
        return String.format(Locale.ROOT, "%0" + width + "d", value);
    }
}
