package com.opeshealth.inpatient_acute.application;

public class InpatientException extends RuntimeException {
    public enum Kind { NOT_FOUND, FORBIDDEN, FACILITY_FORBIDDEN, INVALID, VERSION_CONFLICT, IDEMPOTENCY_CONFLICT, NOT_CONFIGURED }

    private final Kind kind;

    public InpatientException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public Kind kind() { return kind; }
}
