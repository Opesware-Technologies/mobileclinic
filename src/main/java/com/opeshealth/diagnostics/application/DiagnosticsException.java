package com.opeshealth.diagnostics.application;

public class DiagnosticsException extends RuntimeException {
    public enum Kind { NOT_FOUND, FORBIDDEN, FACILITY_FORBIDDEN, INVALID, VERSION_CONFLICT, IDEMPOTENCY_CONFLICT, PRECONDITION_FAILED, NOT_CONFIGURED }

    private final Kind kind;

    public DiagnosticsException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public Kind kind() { return kind; }
}
