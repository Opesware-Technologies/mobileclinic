package com.opeshealth.platform.application;

public class UserMembershipException extends RuntimeException {
    public enum Kind { NOT_FOUND, FORBIDDEN, INVALID, CONFLICT }

    private final Kind kind;

    public UserMembershipException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public Kind kind() { return kind; }
}
