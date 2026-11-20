package com.opeshealth.workforce.application;

public class WorkforceException extends RuntimeException {
    public enum Kind { NOT_FOUND, FORBIDDEN, FACILITY_FORBIDDEN, INVALID, VERSION_CONFLICT, IDEMPOTENCY_CONFLICT, SHIFT_OVERLAP, PAY_NOT_CONFIGURED, SEPARATION_OF_DUTIES, STATE_CONFLICT }

    private final Kind kind;

    public WorkforceException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public Kind kind() { return kind; }
}
