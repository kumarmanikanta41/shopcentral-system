package com.shopcentral.product.catalog;

import java.util.List;

import com.shopcentral.product.api.ApiException;
import com.shopcentral.product.catalog.CatalogModels.CheckoutVariant;
import com.shopcentral.product.catalog.CatalogModels.ProductDetail;
import com.shopcentral.product.catalog.CatalogModels.ProductPage;
import com.shopcentral.product.catalog.CatalogModels.ProductSummary;
import com.shopcentral.product.catalog.CatalogModels.VariantView;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CatalogService {
    private static final RowMapper<ProductSummary> SUMMARY_MAPPER = (rs, row) -> new ProductSummary(
            rs.getLong("id"), rs.getString("name"), rs.getString("slug"), rs.getString("description"),
            rs.getObject("price_minor", Long.class), rs.getString("currency_code"), rs.getBoolean("available"));
    private static final RowMapper<VariantView> VARIANT_MAPPER = (rs, row) -> {
        int onHand = rs.getInt("on_hand_quantity");
        int reserved = rs.getInt("reserved_quantity");
        return new VariantView(rs.getLong("variant_id"), rs.getString("sku"),
                rs.getLong("unit_price_minor"), rs.getString("currency_code"),
                rs.getBoolean("is_active"), onHand, reserved, onHand - reserved);
    };

    private final JdbcTemplate jdbc;

    public CatalogService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public ProductPage list(int page, int size, String query, Long categoryId, Long minPriceMinor,
                            Long maxPriceMinor, Boolean available, String tag, String sort, String direction) {
        StringBuilder conditions = new StringBuilder(" WHERE p.product_status = 'ACTIVE'");
        java.util.ArrayList<Object> args = new java.util.ArrayList<>();
        appendFilters(conditions, args, query, categoryId, minPriceMinor, maxPriceMinor, available, tag);
        String joins = " FROM products p LEFT JOIN product_variants v "
                + "ON v.product_id = p.id AND v.is_active = TRUE "
                + "LEFT JOIN inventory i ON i.variant_id = v.id";
        long total = jdbc.queryForObject("SELECT COUNT(DISTINCT p.id)" + joins + conditions, Long.class, args.toArray());
        String orderColumn = switch (sort) {
            case "name" -> "p.name";
            case "price" -> "MIN(v.unit_price_minor)";
            case "createdAt" -> "p.created_at";
            case "id" -> "p.id";
            default -> throw ApiException.invalid("Unsupported sort field");
        };
        String orderDirection = "desc".equalsIgnoreCase(direction) ? "DESC" : "ASC";
        String sql = "SELECT p.id, p.name, p.slug, p.description, MIN(v.unit_price_minor) AS price_minor, "
                + "MIN(v.currency_code) AS currency_code, "
                + "MAX(CASE WHEN COALESCE(i.on_hand_quantity, 0) > COALESCE(i.reserved_quantity, 0) "
                + "THEN 1 ELSE 0 END) AS available"
                + joins + conditions + " GROUP BY p.id, p.name, p.slug, p.description, p.created_at "
                + "ORDER BY " + orderColumn + " " + orderDirection + ", p.id ASC LIMIT ? OFFSET ?";
        args.add(size);
        args.add((long) page * size);
        List<ProductSummary> items = jdbc.query(sql, SUMMARY_MAPPER, args.toArray());
        int totalPages = total == 0 ? 0 : (int) Math.ceil((double) total / size);
        return new ProductPage(items, page, size, total, totalPages);
    }

    private static void appendFilters(StringBuilder conditions, List<Object> args, String query, Long categoryId,
                                      Long minPriceMinor, Long maxPriceMinor, Boolean available, String tag) {
        if (query != null && !query.isBlank()) {
            conditions.append(" AND (LOWER(p.name) LIKE ? OR LOWER(COALESCE(p.description, '')) LIKE ?)");
            String pattern = "%" + query.trim().toLowerCase(java.util.Locale.ROOT) + "%";
            args.add(pattern);
            args.add(pattern);
        }
        if (categoryId != null) {
            conditions.append(" AND EXISTS (SELECT 1 FROM product_categories pc "
                    + "JOIN categories c ON c.id = pc.category_id AND c.is_active = TRUE "
                    + "WHERE pc.product_id = p.id AND pc.category_id = ?)");
            args.add(categoryId);
        }
        if (minPriceMinor != null || maxPriceMinor != null) {
            conditions.append(" AND EXISTS (SELECT 1 FROM product_variants pv WHERE pv.product_id = p.id "
                    + "AND pv.is_active = TRUE");
            if (minPriceMinor != null) {
                conditions.append(" AND pv.unit_price_minor >= ?");
                args.add(minPriceMinor);
            }
            if (maxPriceMinor != null) {
                conditions.append(" AND pv.unit_price_minor <= ?");
                args.add(maxPriceMinor);
            }
            conditions.append(")");
        }
        if (Boolean.TRUE.equals(available)) {
            conditions.append(" AND EXISTS (SELECT 1 FROM product_variants pv JOIN inventory pi "
                    + "ON pi.variant_id = pv.id WHERE pv.product_id = p.id AND pv.is_active = TRUE "
                    + "AND pi.on_hand_quantity > pi.reserved_quantity)");
        } else if (Boolean.FALSE.equals(available)) {
            conditions.append(" AND NOT EXISTS (SELECT 1 FROM product_variants pv JOIN inventory pi "
                    + "ON pi.variant_id = pv.id WHERE pv.product_id = p.id AND pv.is_active = TRUE "
                    + "AND pi.on_hand_quantity > pi.reserved_quantity)");
        }
        if (tag != null && !tag.isBlank()) {
            conditions.append(" AND EXISTS (SELECT 1 FROM product_tags pt JOIN tags t ON t.id = pt.tag_id "
                    + "WHERE pt.product_id = p.id AND t.slug = ?)");
            args.add(tag);
        }
    }

    public ProductDetail getActiveProduct(long id) {
        ProductDetail detail = loadProduct(id, true);
        if (detail == null) {
            throw ApiException.notFound("Product not found");
        }
        return detail;
    }

    public CheckoutVariant getCheckoutVariant(long variantId) {
        List<CheckoutVariant> results = jdbc.query("""
                SELECT p.id AS product_id, v.id AS variant_id, p.name AS product_name, v.sku,
                       v.unit_price_minor, v.currency_code, v.is_active,
                       p.product_status = 'ACTIVE' AND v.is_active = TRUE AS active,
                       (p.product_status = 'ACTIVE' AND v.is_active = TRUE
                         AND COALESCE(i.on_hand_quantity, 0) > COALESCE(i.reserved_quantity, 0)) AS available
                FROM product_variants v
                JOIN products p ON p.id = v.product_id
                LEFT JOIN inventory i ON i.variant_id = v.id
                WHERE v.id = ? AND p.product_status = 'ACTIVE' AND v.is_active = TRUE
                """, (rs, row) -> new CheckoutVariant(rs.getLong("product_id"), rs.getLong("variant_id"),
                rs.getString("product_name"), rs.getString("sku"), rs.getLong("unit_price_minor"),
                rs.getString("currency_code"), rs.getBoolean("active"), rs.getBoolean("available")), variantId);
        if (results.isEmpty()) {
            throw ApiException.notFound("Active variant not found");
        }
        return results.getFirst();
    }

    @Transactional
    public ProductDetail create(ProductUpsertRequest request) {
        validateReferences(request);
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var statement = connection.prepareStatement(
                    "INSERT INTO products (brand_id, name, slug, description, product_status) "
                            + "VALUES (?, ?, ?, ?, 'DRAFT')", new String[]{"id"});
            statement.setObject(1, request.brandId());
            statement.setString(2, request.name().trim());
            statement.setString(3, request.slug());
            statement.setString(4, request.description());
            return statement;
        }, keyHolder);
        long id = keyHolder.getKey().longValue();
        replaceCategories(id, request.categoryIds());
        saveVariants(id, request.variants());
        return loadProduct(id, false);
    }

    @Transactional
    public ProductDetail update(long id, ProductUpsertRequest request) {
        if (!exists("SELECT COUNT(*) FROM products WHERE id = ?", id)) {
            throw ApiException.notFound("Product not found");
        }
        validateReferences(request);
        jdbc.update("UPDATE products SET brand_id = ?, name = ?, slug = ?, description = ? WHERE id = ?",
                request.brandId(), request.name().trim(), request.slug(), request.description(), id);
        replaceCategories(id, request.categoryIds());
        saveVariants(id, request.variants());
        return loadProduct(id, false);
    }

    @Transactional
    public ProductDetail setActive(long id, boolean active) {
        if (!exists("SELECT COUNT(*) FROM products WHERE id = ?", id)) {
            throw ApiException.notFound("Product not found");
        }
        if (active) {
            boolean hasCategory = exists("SELECT COUNT(*) FROM product_categories pc JOIN categories c "
                    + "ON c.id = pc.category_id AND c.is_active = TRUE WHERE pc.product_id = ?", id);
            boolean hasVariant = exists("SELECT COUNT(*) FROM product_variants WHERE product_id = ? AND is_active = TRUE", id);
            if (!hasCategory || !hasVariant) {
                throw ApiException.conflict("An active product requires an active category and at least one active variant");
            }
        }
        jdbc.update("UPDATE products SET product_status = ? WHERE id = ?", active ? "ACTIVE" : "INACTIVE", id);
        return loadProduct(id, false);
    }

    private void validateReferences(ProductUpsertRequest request) {
        if (request.categoryIds().stream().distinct().count() != request.categoryIds().size()) {
            throw ApiException.invalid("Categories must not be repeated");
        }
        long categoryCount = jdbc.queryForObject("SELECT COUNT(*) FROM categories WHERE is_active = TRUE "
                + "AND id IN (" + String.join(",", java.util.Collections.nCopies(request.categoryIds().size(), "?")) + ")",
                Long.class, request.categoryIds().toArray());
        if (categoryCount != request.categoryIds().stream().distinct().count()) {
            throw ApiException.invalid("All categories must exist, be active, and be unique");
        }
        if (request.brandId() != null && !exists("SELECT COUNT(*) FROM brands WHERE id = ?", request.brandId())) {
            throw ApiException.invalid("Brand does not exist");
        }
    }

    private void replaceCategories(long productId, List<Long> categoryIds) {
        jdbc.update("DELETE FROM product_categories WHERE product_id = ?", productId);
        for (int index = 0; index < categoryIds.size(); index++) {
            jdbc.update("INSERT INTO product_categories (product_id, category_id, is_primary) VALUES (?, ?, ?)",
                    productId, categoryIds.get(index), index == 0);
        }
    }

    private void saveVariants(long productId, List<ProductVariantRequest> variants) {
        java.util.HashSet<Long> submitted = new java.util.HashSet<>();
        for (ProductVariantRequest variant : variants) {
            if (variant.id() == null) {
                KeyHolder holder = new GeneratedKeyHolder();
                jdbc.update(connection -> {
                    var statement = connection.prepareStatement(
                            "INSERT INTO product_variants (product_id, sku, unit_price_minor, currency_code) "
                                    + "VALUES (?, ?, ?, ?)", new String[]{"id"});
                    statement.setLong(1, productId);
                    statement.setString(2, variant.sku());
                    statement.setLong(3, variant.unitPriceMinor());
                    statement.setString(4, variant.currencyCode());
                    return statement;
                }, holder);
                long variantId = holder.getKey().longValue();
                jdbc.update("INSERT INTO inventory (variant_id) VALUES (?)", variantId);
            } else {
                if (!submitted.add(variant.id())) {
                    throw ApiException.invalid("Variant IDs must not be repeated");
                }
                int changed = jdbc.update("UPDATE product_variants SET sku = ?, unit_price_minor = ?, "
                                + "currency_code = ? WHERE id = ? AND product_id = ?",
                        variant.sku(), variant.unitPriceMinor(), variant.currencyCode(), variant.id(), productId);
                if (changed != 1) {
                    throw ApiException.invalid("Variant does not belong to this product");
                }
            }
        }
    }

    private ProductDetail loadProduct(long id, boolean activeOnly) {
        List<ProductDetail> products = jdbc.query("SELECT id, name, slug, description, product_status FROM products "
                        + "WHERE id = ?" + (activeOnly ? " AND product_status = 'ACTIVE'" : ""),
                (rs, row) -> new ProductDetail(rs.getLong("id"), rs.getString("name"), rs.getString("slug"),
                        rs.getString("description"), rs.getString("product_status"), List.of(), List.of()), id);
        if (products.isEmpty()) {
            return null;
        }
        ProductDetail product = products.getFirst();
        var categories = jdbc.query("SELECT c.id, c.name, c.slug FROM product_categories pc "
                        + "JOIN categories c ON c.id = pc.category_id WHERE pc.product_id = ? "
                        + (activeOnly ? "AND c.is_active = TRUE " : "")
                        + "ORDER BY pc.is_primary DESC, c.id",
                (rs, row) -> new CatalogModels.CategorySummary(rs.getLong("id"), rs.getString("name"),
                        rs.getString("slug")), id);
        var variants = jdbc.query("SELECT v.id AS variant_id, v.sku, v.unit_price_minor, v.currency_code, "
                        + "v.is_active, COALESCE(i.on_hand_quantity, 0) AS on_hand_quantity, "
                        + "COALESCE(i.reserved_quantity, 0) AS reserved_quantity FROM product_variants v "
                        + "LEFT JOIN inventory i ON i.variant_id = v.id WHERE v.product_id = ? "
                        + (activeOnly ? "AND v.is_active = TRUE " : "")
                        + "ORDER BY v.id", VARIANT_MAPPER, id);
        return new ProductDetail(product.id(), product.name(), product.slug(), product.description(), product.status(),
                categories, variants);
    }

    private boolean exists(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args) > 0;
    }
}
