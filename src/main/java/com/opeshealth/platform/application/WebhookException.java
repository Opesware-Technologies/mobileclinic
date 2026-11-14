package com.opeshealth.platform.application;

public class WebhookException extends RuntimeException {
    public enum Kind { NOT_FOUND, FORBIDDEN, INVALID, IDEMPOTENCY_CONFLICT, CONFLICT }

    private final Kind kind;

    public WebhookException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public Kind kind() { return kind; }
}
