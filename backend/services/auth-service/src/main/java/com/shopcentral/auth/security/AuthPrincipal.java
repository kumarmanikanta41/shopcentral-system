package com.shopcentral.auth.security;

import java.util.List;

public record AuthPrincipal(String subject, List<String> roles, List<String> permissions) {
    public AuthPrincipal {
        roles = List.copyOf(roles);
        permissions = List.copyOf(permissions);
    }
}
