package com.opeshealth.research_ctms.application;

public class ResearchException extends RuntimeException {
    public enum Kind { NOT_FOUND, FORBIDDEN, FACILITY_FORBIDDEN, INVALID, VERSION_CONFLICT, IDEMPOTENCY_CONFLICT, PRECONDITION_REQUIRED, PRECONDITION_FAILED }

    private final Kind kind;

    public ResearchException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public Kind kind() { return kind; }
}
