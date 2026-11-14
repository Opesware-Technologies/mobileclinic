package com.opeshealth.platform.application.records;

/** Errors of the generic clinical record service; each module's API maps them to RFC 9457 problems. */
public class ClinicalRecordException extends RuntimeException {
    public enum Kind { NOT_FOUND, FORBIDDEN, FACILITY_FORBIDDEN, INVALID, IDEMPOTENCY_CONFLICT, VERSION_CONFLICT, DUPLICATE }

    private final Kind kind;

    public ClinicalRecordException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public Kind kind() { return kind; }
}
