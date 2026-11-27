package com.opeshealth.patient_engagement.application;

public class EngagementException extends RuntimeException {
    public enum Kind { NOT_FOUND, FORBIDDEN, FACILITY_FORBIDDEN, INVALID, IDEMPOTENCY_CONFLICT, CONFLICT,
        /** 413: an uploaded file is larger than the tenant limit. */ PAYLOAD_TOO_LARGE,
        /** 415: an uploaded file's type is not accepted (or its content does not match). */ UNSUPPORTED_MEDIA_TYPE }

    private final Kind kind;

    public EngagementException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public Kind kind() { return kind; }
}
