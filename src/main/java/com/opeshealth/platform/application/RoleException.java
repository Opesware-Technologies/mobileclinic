package com.opeshealth.platform.application;

public class RoleException extends RuntimeException {
    public enum Kind { NOT_FOUND, FORBIDDEN, INVALID, PRECONDITION_FAILED }

    private final Kind kind;

    public RoleException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public Kind kind() { return kind; }
}
