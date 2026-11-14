package com.opeshealth.hospital_operations.application;

public class OperationsException extends RuntimeException {
    public enum Kind { NOT_FOUND, FORBIDDEN, FACILITY_FORBIDDEN, INVALID, VERSION_CONFLICT, IDEMPOTENCY_CONFLICT, CONFLICT }

    private final Kind kind;

    public OperationsException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public Kind kind() { return kind; }
}
