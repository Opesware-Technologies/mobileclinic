package com.opeshealth.care_plans.application;

/** Errors of the care_plans module, mapped to RFC 9457 problems by the api layer. */
public class CarePlanException extends RuntimeException {
    public enum Kind { NOT_FOUND, FORBIDDEN, FACILITY_FORBIDDEN, INVALID, IDEMPOTENCY_CONFLICT, VERSION_CONFLICT, STATE_CONFLICT, NOT_CONFIGURED }
    private final Kind kind;
    public CarePlanException(Kind kind, String message) { super(message); this.kind = kind; }
    public Kind kind() { return kind; }
}
