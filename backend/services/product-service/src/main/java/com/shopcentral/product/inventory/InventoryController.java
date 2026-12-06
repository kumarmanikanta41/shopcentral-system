package com.shopcentral.product.inventory;

import com.shopcentral.product.api.ApiEnvelope;
import com.shopcentral.product.api.RequestIdFilter;
import com.shopcentral.product.inventory.InventoryModels.InventoryAdjustmentRequest;
import com.shopcentral.product.inventory.InventoryModels.InventoryView;
import com.shopcentral.product.inventory.InventoryModels.ReservationRequest;
import com.shopcentral.product.inventory.InventoryModels.ReservationView;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/inventory")
@Tag(name = "Inventory")
public class InventoryController {
    private final InventoryService inventory;

    public InventoryController(InventoryService inventory) {
        this.inventory = inventory;
    }

    @GetMapping("/variants/{variantId}")
    @Operation(summary = "Read inventory for a variant; requires inventory.read")
    @SecurityRequirement(name = "bearer-jwt")
    public ApiEnvelope<InventoryView> get(@PathVariable @Positive long variantId, HttpServletRequest request) {
        return ApiEnvelope.of(inventory.get(variantId), requestId(request));
    }

    @PatchMapping("/variants/{variantId}")
    @Operation(summary = "Adjust on-hand stock; requires inventory.adjust")
    @SecurityRequirement(name = "bearer-jwt")
    public ApiEnvelope<InventoryView> adjust(@PathVariable @Positive long variantId,
                                              @Valid @RequestBody InventoryAdjustmentRequest body,
                                              HttpServletRequest request) {
        return ApiEnvelope.of(inventory.adjust(variantId, body), requestId(request));
    }

    @PostMapping("/reservations")
    @org.springframework.web.bind.annotation.ResponseStatus(org.springframework.http.HttpStatus.CREATED)
    @Operation(summary = "Reserve stock for checkout; requires inventory.reserve")
    @SecurityRequirement(name = "bearer-jwt")
    public ApiEnvelope<ReservationView> reserve(@Valid @RequestBody ReservationRequest body,
                                                 HttpServletRequest request) {
        return ApiEnvelope.of(inventory.reserve(body), requestId(request));
    }

    @PostMapping("/reservations/{reservationId}/release")
    @Operation(summary = "Release an active checkout reservation; requires inventory.reserve")
    @SecurityRequirement(name = "bearer-jwt")
    public ApiEnvelope<ReservationView> release(@PathVariable @Positive long reservationId,
                                                 HttpServletRequest request) {
        return ApiEnvelope.of(inventory.release(reservationId), requestId(request));
    }

    private static String requestId(HttpServletRequest request) {
        Object value = request.getAttribute(RequestIdFilter.ATTRIBUTE);
        return value == null ? "" : value.toString();
    }
}
