package com.shopcentral.payment.domain;

import org.springframework.http.HttpStatus;

public class PaymentException extends RuntimeException {
    private final HttpStatus status;
    private final String code;

    public PaymentException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }

    public static PaymentException notFound() {
        return new PaymentException(HttpStatus.NOT_FOUND, "PAYMENT_NOT_FOUND", "Payment was not found");
    }

    public static PaymentException forbidden() {
        return new PaymentException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Permission denied");
    }

    public static PaymentException conflict(String message) {
        return new PaymentException(HttpStatus.CONFLICT, "PAYMENT_CONFLICT", message);
    }

    public static PaymentException invalid(String message) {
        return new PaymentException(HttpStatus.UNPROCESSABLE_ENTITY, "PAYMENT_INVALID", message);
    }

    public static PaymentException dependencyUnavailable() {
        return new PaymentException(HttpStatus.SERVICE_UNAVAILABLE, "ORDER_SERVICE_UNAVAILABLE",
                "Order ownership or payment details could not be verified");
    }
}
