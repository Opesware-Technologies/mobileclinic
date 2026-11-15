package com.opeshealth.revenue_cycle.application;

public class RevenueException extends RuntimeException {
    public enum Kind { NOT_FOUND, FORBIDDEN, FACILITY_FORBIDDEN, INVALID, VERSION_CONFLICT, IDEMPOTENCY_CONFLICT, SEPARATION_OF_DUTIES }

    private final Kind kind;

    public RevenueException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public Kind kind() { return kind; }
}
