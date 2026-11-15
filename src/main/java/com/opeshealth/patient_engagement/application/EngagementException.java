package com.opeshealth.patient_engagement.application;

public class EngagementException extends RuntimeException {
    public enum Kind { NOT_FOUND, FORBIDDEN, FACILITY_FORBIDDEN, INVALID, IDEMPOTENCY_CONFLICT, CONFLICT }

    private final Kind kind;

    public EngagementException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public Kind kind() { return kind; }
}
