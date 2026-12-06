package com.shopcentral.userservice.api;

import com.shopcentral.userservice.api.dto.ProfileResponse;
import com.shopcentral.userservice.api.dto.ProfileUpdateRequest;
import com.shopcentral.userservice.service.UserProfileService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users/me")
@Tag(name = "Self profile")
@SecurityRequirement(name = "bearer-jwt")
public class UserController {
    private final UserProfileService service;

    public UserController(UserProfileService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "Read the authenticated user's profile")
    public ProfileResponse getProfile(@AuthenticationPrincipal Jwt jwt) {
        return service.getProfile(subjectId(jwt));
    }

    @PutMapping
    @ResponseStatus(HttpStatus.OK)
    @Operation(summary = "Replace editable fields on the authenticated user's profile")
    public ProfileResponse updateProfile(@AuthenticationPrincipal Jwt jwt,
                                         @Valid @RequestBody ProfileUpdateRequest request) {
        return service.updateProfile(subjectId(jwt), request);
    }

    static long subjectId(Jwt jwt) {
        return Long.parseLong(jwt.getSubject());
    }
}
