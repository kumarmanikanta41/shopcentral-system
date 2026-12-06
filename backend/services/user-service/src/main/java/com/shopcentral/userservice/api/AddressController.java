package com.shopcentral.userservice.api;

import com.shopcentral.userservice.api.dto.AddressRequest;
import com.shopcentral.userservice.api.dto.AddressResponse;
import com.shopcentral.userservice.service.UserProfileService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/users/me/addresses")
@Tag(name = "Self addresses")
@SecurityRequirement(name = "bearer-jwt")
public class AddressController {
    private final UserProfileService service;

    public AddressController(UserProfileService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "List the authenticated user's addresses")
    public List<AddressResponse> list(@AuthenticationPrincipal Jwt jwt) {
        return service.listAddresses(UserController.subjectId(jwt));
    }

    @GetMapping("/{addressId}")
    @Operation(summary = "Read an owned address")
    public AddressResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable long addressId) {
        return service.getAddress(UserController.subjectId(jwt), addressId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create an address for the authenticated user")
    public AddressResponse create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody AddressRequest request) {
        return service.createAddress(UserController.subjectId(jwt), request);
    }

    @PutMapping("/{addressId}")
    @Operation(summary = "Replace an owned address")
    public AddressResponse update(@AuthenticationPrincipal Jwt jwt,
                                  @PathVariable long addressId,
                                  @Valid @RequestBody AddressRequest request) {
        return service.updateAddress(UserController.subjectId(jwt), addressId, request);
    }

    @DeleteMapping("/{addressId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete an owned address")
    public void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable long addressId) {
        service.deleteAddress(UserController.subjectId(jwt), addressId);
    }
}
