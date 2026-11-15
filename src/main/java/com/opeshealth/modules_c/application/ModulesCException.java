package com.opeshealth.modules_c.application;

public class ModulesCException extends RuntimeException {
    public enum Kind { NOT_FOUND, FORBIDDEN, FACILITY_FORBIDDEN, INVALID, IDEMPOTENCY_CONFLICT, VERSION_CONFLICT }

    private final Kind kind;

    public ModulesCException(Kind kind, String message) { super(message); this.kind = kind; }

    public Kind kind() { return kind; }
}
