package com.shopcentral.auth.api;

import com.shopcentral.auth.security.AuthPrincipal;
import com.shopcentral.auth.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/users")
@Validated
@Tag(name = "Access administration", description = "Audited account and role administration")
@SecurityRequirement(name = "bearerAuth")
public class AuthAdminController {
    private final AuthService authService;

    public AuthAdminController(AuthService authService) {
        this.authService = authService;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('customers.read.limited')")
    @Operation(summary = "Search accounts using a bounded email prefix and status filter")
    public AuthAdminResponses.UserPage searchUsers(
            @RequestParam(required = false) String emailPrefix,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return authService.searchUsers(emailPrefix, status, page, size);
    }

    @PatchMapping("/{userId}/status")
    @PreAuthorize("hasAuthority('customers.deactivate')")
    @Operation(summary = "Activate or disable an account with an audit reason")
    public AuthAdminResponses.User updateStatus(
            @PathVariable long userId,
            @Valid @RequestBody AuthAdminRequests.AccountStatusUpdate request,
            @AuthenticationPrincipal AuthPrincipal actor,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId) {
        return authService.updateAccountStatus(userId, request.status(), request.reason(),
                actor.subject(), requestId);
    }

    @GetMapping("/{userId}/roles")
    @PreAuthorize("hasAuthority('access.roles.assign')")
    @Operation(summary = "List role assignments, including expiry and assignment eligibility")
    public java.util.List<AuthAdminResponses.Role> listRoles(@PathVariable long userId) {
        return authService.listUserRoles(userId);
    }

    @PostMapping("/{userId}/roles")
    @PreAuthorize("hasAuthority('access.roles.assign')")
    @Operation(summary = "Assign an eligible role with an audit reason")
    public AuthAdminResponses.Role assignRole(
            @PathVariable long userId,
            @Valid @RequestBody AuthAdminRequests.RoleGrant request,
            @AuthenticationPrincipal AuthPrincipal actor,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId) {
        return authService.assignRole(userId, request, actor.subject(), requestId);
    }

    @DeleteMapping("/{userId}/roles/{roleCode}")
    @PreAuthorize("hasAuthority('access.roles.assign')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Revoke a role assignment with an audit reason")
    public void revokeRole(
            @PathVariable long userId,
            @PathVariable String roleCode,
            @RequestParam @jakarta.validation.constraints.NotBlank
            @jakarta.validation.constraints.Size(max = 500) String reason,
            @AuthenticationPrincipal AuthPrincipal actor,
            @RequestHeader(value = "X-Request-ID", required = false) String requestId) {
        authService.revokeRole(userId, roleCode, reason, actor.subject(), requestId);
    }
}
