package com.shopcentral.product.inventory;

import java.util.List;

import com.shopcentral.product.api.ApiEnvelope;
import com.shopcentral.product.api.RequestIdFilter;
import com.shopcentral.product.config.InternalServiceTokenVerifier;
import com.shopcentral.product.inventory.InventoryModels.ReservationRequest;
import com.shopcentral.product.inventory.InventoryModels.ReservationView;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/api/v1/inventory")
@Hidden
public class InternalInventoryController {
    private static final String INTERNAL_TOKEN_HEADER = "X-Internal-Service-Token";

    private final InventoryService inventory;
    private final InternalServiceTokenVerifier tokenVerifier;

    public InternalInventoryController(
            InventoryService inventory,
            InternalServiceTokenVerifier tokenVerifier) {
        this.inventory = inventory;
        this.tokenVerifier = tokenVerifier;
    }

    @PostMapping("/reservations")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiEnvelope<ReservationView> reserve(
            @RequestHeader(value = INTERNAL_TOKEN_HEADER, required = false) String token,
            @Valid @RequestBody ReservationRequest body,
            HttpServletRequest request) {
        tokenVerifier.requireValid(token);
        return ApiEnvelope.of(inventory.reserve(body), requestId(request));
    }

    @PostMapping("/orders/{orderId}/reservations/commit")
    public ApiEnvelope<List<ReservationView>> commitOrder(
            @RequestHeader(value = INTERNAL_TOKEN_HEADER, required = false) String token,
            @PathVariable @Positive long orderId,
            HttpServletRequest request) {
        tokenVerifier.requireValid(token);
        return ApiEnvelope.of(inventory.commitOrder(orderId), requestId(request));
    }

    @PostMapping("/orders/{orderId}/reservations/release")
    public ApiEnvelope<List<ReservationView>> releaseOrder(
            @RequestHeader(value = INTERNAL_TOKEN_HEADER, required = false) String token,
            @PathVariable @Positive long orderId,
            HttpServletRequest request) {
        tokenVerifier.requireValid(token);
        return ApiEnvelope.of(inventory.releaseOrder(orderId), requestId(request));
    }

    private static String requestId(HttpServletRequest request) {
        Object value = request.getAttribute(RequestIdFilter.ATTRIBUTE);
        return value == null ? "" : value.toString();
    }
}
