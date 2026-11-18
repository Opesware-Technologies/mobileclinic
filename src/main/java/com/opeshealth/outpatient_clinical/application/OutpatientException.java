package com.opeshealth.outpatient_clinical.application;

public class OutpatientException extends RuntimeException {
    public enum Kind { NOT_FOUND, FORBIDDEN, FACILITY_FORBIDDEN, INVALID, IDEMPOTENCY_CONFLICT, CONFLICT, PRECONDITION_FAILED }

    private final Kind kind;

    public OutpatientException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public Kind kind() { return kind; }
}
