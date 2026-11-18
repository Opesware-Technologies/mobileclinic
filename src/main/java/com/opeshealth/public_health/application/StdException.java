package com.opeshealth.public_health.application;

public class StdException extends RuntimeException {
    public enum Kind { NOT_FOUND, FORBIDDEN, FACILITY_FORBIDDEN, INVALID, IDEMPOTENCY_CONFLICT, VERSION_CONFLICT, PRECONDITION_FAILED, NOT_CONFIGURED }

    private final Kind kind;

    public StdException(Kind kind, String message) { super(message); this.kind = kind; }

    public Kind kind() { return kind; }
}
