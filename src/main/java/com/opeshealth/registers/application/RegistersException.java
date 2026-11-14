package com.opeshealth.registers.application;

public class RegistersException extends RuntimeException {
    public enum Kind { NOT_FOUND, FORBIDDEN, FACILITY_FORBIDDEN, INVALID, IDEMPOTENCY_CONFLICT, VERSION_CONFLICT }

    private final Kind kind;

    public RegistersException(Kind kind, String message) { super(message); this.kind = kind; }

    public Kind kind() { return kind; }
}
