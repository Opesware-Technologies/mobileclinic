package com.opeshealth.platform.application;

public class SyncReviewException extends RuntimeException {
    public enum Kind { NOT_FOUND, FORBIDDEN, INVALID, CONFLICT, PRECONDITION_FAILED, PRECONDITION_REQUIRED }

    private final Kind kind;

    public SyncReviewException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public Kind kind() { return kind; }
}
