package com.shopcentral.cart.api;

import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;

public final class AuthenticatedOwner {
    private AuthenticatedOwner() {
    }

    public static long from(Jwt jwt) {
        String subject = jwt.getSubject();
        if (subject == null || !subject.matches("[1-9][0-9]*")) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_TOKEN_SUBJECT",
                    "The bearer token subject is invalid");
        }
        try {
            return Long.parseLong(subject);
        } catch (NumberFormatException exception) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_TOKEN_SUBJECT",
                    "The bearer token subject is invalid");
        }
    }
}
