package com.shopcentral.auth.api;

import com.shopcentral.auth.security.AuthPrincipal;
import com.shopcentral.auth.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentication", description = "Customer authentication and session management")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Register a customer account; only ROLE_USER is assigned")
    public AuthResponses.Token register(@Valid @RequestBody AuthRequests.Credentials request) {
        return authService.register(request);
    }

    @PostMapping("/login")
    @Operation(summary = "Authenticate using email and password")
    public AuthResponses.Token login(@Valid @RequestBody AuthRequests.Credentials request) {
        return authService.login(request);
    }

    @PostMapping("/refresh")
    @Operation(summary = "Rotate a single-use refresh token")
    public AuthResponses.Token refresh(@Valid @RequestBody AuthRequests.Refresh request) {
        return authService.refresh(request.refreshToken());
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Revoke the authenticated user's refresh token")
    @SecurityRequirement(name = "bearerAuth")
    public void logout(
            @Valid @RequestBody AuthRequests.Logout request,
            @AuthenticationPrincipal AuthPrincipal principal) {
        authService.logout(request.refreshToken(), principal.subject());
    }

    @GetMapping("/me")
    @Operation(summary = "Get the authenticated user's identity and authorization claims")
    @SecurityRequirement(name = "bearerAuth")
    public AuthResponses.Me me(@AuthenticationPrincipal AuthPrincipal principal) {
        return authService.me(principal);
    }
}
