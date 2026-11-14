package com.opeshealth.platform.application.identity;

public class IdentityAdminException extends RuntimeException {
    public enum Kind { NOT_FOUND, FORBIDDEN, INVALID, CONFLICT }

    private final Kind kind;

    public IdentityAdminException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public Kind kind() { return kind; }
}
