package com.opeshealth.platform.application;

/** Domain errors of the generic tenant document store; mapped to RFC 9457 problems by the web layer. */
public class DocumentStoreException extends RuntimeException {
    public enum Kind { NOT_FOUND, VERSION_CONFLICT, FACILITY_FORBIDDEN, IDEMPOTENCY_CONFLICT, INVALID }

    private final Kind kind;

    public DocumentStoreException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }
}
