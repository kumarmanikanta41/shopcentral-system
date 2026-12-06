package com.shopcentral.notification.service;

public class NotificationProcessingException extends RuntimeException {
    public NotificationProcessingException() {
        super("Notification processing failed");
    }
}
