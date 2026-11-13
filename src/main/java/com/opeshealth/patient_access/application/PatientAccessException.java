package com.opeshealth.patient_access.application;

public class PatientAccessException extends RuntimeException {
    public enum Kind { NOT_FOUND, VERSION_CONFLICT, FORBIDDEN, FACILITY_FORBIDDEN, INVALID, IDEMPOTENCY_CONFLICT }

    private final Kind kind;

    public PatientAccessException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public Kind kind() { return kind; }
}
