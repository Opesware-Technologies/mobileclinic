package com.opeshealth.platform.application;

public class RulePolicyException extends RuntimeException {
    public enum Kind { FORBIDDEN, INVALID, NOT_FOUND, VERSION_CONFLICT, IDEMPOTENCY_CONFLICT, SEPARATION_OF_DUTIES }

    private final Kind kind;

    public RulePolicyException(Kind kind, String message) { super(message); this.kind = kind; }

    public Kind kind() { return kind; }
}
