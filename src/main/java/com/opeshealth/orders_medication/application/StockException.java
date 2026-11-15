package com.opeshealth.orders_medication.application;

public class StockException extends RuntimeException {
    public enum Kind { NOT_FOUND, FORBIDDEN, FACILITY_FORBIDDEN, INVALID, IDEMPOTENCY_CONFLICT, NOT_CONFIGURED, VERSION_CONFLICT, CONFLICT }

    private final Kind kind;

    public StockException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public Kind kind() { return kind; }
}
