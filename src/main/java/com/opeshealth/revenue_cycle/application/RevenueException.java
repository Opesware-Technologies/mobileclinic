package com.opeshealth.revenue_cycle.application;

public class RevenueException extends RuntimeException {
    public enum Kind { NOT_FOUND, FORBIDDEN, FACILITY_FORBIDDEN, INVALID, VERSION_CONFLICT, IDEMPOTENCY_CONFLICT, SEPARATION_OF_DUTIES,
        /** The resource is in a state that refuses the request (409), e.g. a mobile-money collection is already pending for the invoice. */ STATE_CONFLICT }

    private final Kind kind;

    public RevenueException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public Kind kind() { return kind; }
}
