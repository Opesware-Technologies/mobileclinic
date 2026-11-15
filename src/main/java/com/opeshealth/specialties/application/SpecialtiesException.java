package com.opeshealth.specialties.application;

public class SpecialtiesException extends RuntimeException {
    public enum Kind { NOT_FOUND, FORBIDDEN, FACILITY_FORBIDDEN, INVALID, IDEMPOTENCY_CONFLICT, PRECONDITION_FAILED }

    private final Kind kind;

    public SpecialtiesException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public Kind kind() { return kind; }
}
