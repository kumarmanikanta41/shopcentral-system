package com.shopcentral.notification.service;

public class InvalidNotificationEventException extends RuntimeException {
    public InvalidNotificationEventException() {
        super("Invalid or unsupported notification event");
    }
}
