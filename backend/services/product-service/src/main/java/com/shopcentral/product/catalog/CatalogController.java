package com.shopcentral.product.catalog;

import java.util.regex.Pattern;

import com.shopcentral.product.api.ApiEnvelope;
import com.shopcentral.product.api.ApiException;
import com.shopcentral.product.api.RequestIdFilter;
import com.shopcentral.product.catalog.CatalogModels.CheckoutVariant;
import com.shopcentral.product.catalog.CatalogModels.ProductDetail;
import com.shopcentral.product.catalog.CatalogModels.ProductPage;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern.Flag;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/products")
@Validated
@Tag(name = "Catalog")
public class CatalogController {
    private static final Pattern TAG_SLUG = Pattern.compile("^[a-z0-9]+(?:-[a-z0-9]+)*$");
    private final CatalogService catalog;

    public CatalogController(CatalogService catalog) {
        this.catalog = catalog;
    }

    @GetMapping
    @Operation(summary = "Browse the active public catalog")
    public ApiEnvelope<ProductPage> list(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) @Positive Long categoryId,
            @RequestParam(required = false) @Min(0) Long minPriceMinor,
            @RequestParam(required = false) @Min(0) Long maxPriceMinor,
            @RequestParam(required = false) Boolean available,
            @RequestParam(required = false) @Size(max = 100) String tag,
            @RequestParam(defaultValue = "name")
                @jakarta.validation.constraints.Pattern(regexp = "^(name|price|createdAt|id)$") String sort,
            @RequestParam(defaultValue = "asc")
                @jakarta.validation.constraints.Pattern(regexp = "^(asc|desc)$", flags = Flag.CASE_INSENSITIVE)
                String direction,
            HttpServletRequest request) {
        if (minPriceMinor != null && maxPriceMinor != null && minPriceMinor > maxPriceMinor) {
            throw ApiException.invalid("minPriceMinor must not exceed maxPriceMinor");
        }
        if (tag != null && !TAG_SLUG.matcher(tag).matches()) {
            throw ApiException.invalid("tag must be a lowercase slug");
        }
        return ApiEnvelope.of(catalog.list(page, size, q, categoryId, minPriceMinor, maxPriceMinor,
                available, tag, sort, direction), requestId(request));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Read an active product and its variants")
    public ApiEnvelope<ProductDetail> detail(@PathVariable @Positive long id, HttpServletRequest request) {
        return ApiEnvelope.of(catalog.getActiveProduct(id), requestId(request));
    }

    @GetMapping("/variants/{variantId}")
    @Operation(summary = "Read current active variant data for checkout")
    public ApiEnvelope<CheckoutVariant> variant(@PathVariable @Positive long variantId,
                                                 HttpServletRequest request) {
        return ApiEnvelope.of(catalog.getCheckoutVariant(variantId), requestId(request));
    }

    @PostMapping
    @ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    @Operation(summary = "Create a draft product")
    @SecurityRequirement(name = "bearer-jwt")
    public ApiEnvelope<ProductDetail> create(@Valid @RequestBody ProductUpsertRequest body,
                                              HttpServletRequest request) {
        return ApiEnvelope.of(catalog.create(body), requestId(request));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update product details and variant prices")
    @SecurityRequirement(name = "bearer-jwt")
    public ApiEnvelope<ProductDetail> update(@PathVariable @Positive long id,
                                              @Valid @RequestBody ProductUpsertRequest body,
                                              HttpServletRequest request) {
        return ApiEnvelope.of(catalog.update(id, body), requestId(request));
    }

    @PatchMapping("/{id}/activation")
    @Operation(summary = "Activate or deactivate a product")
    @SecurityRequirement(name = "bearer-jwt")
    public ApiEnvelope<ProductDetail> activation(@PathVariable @Positive long id,
                                                  @Valid @RequestBody ProductActivationRequest body,
                                                  HttpServletRequest request) {
        return ApiEnvelope.of(catalog.setActive(id, body.active()), requestId(request));
    }

    private static String requestId(HttpServletRequest request) {
        Object value = request.getAttribute(RequestIdFilter.ATTRIBUTE);
        return value == null ? "" : value.toString();
    }
}
