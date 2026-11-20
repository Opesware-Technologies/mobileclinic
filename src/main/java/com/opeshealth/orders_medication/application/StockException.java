package com.opeshealth.orders_medication.application;

public class StockException extends RuntimeException {
    public enum Kind { NOT_FOUND, FORBIDDEN, FACILITY_FORBIDDEN, INVALID, IDEMPOTENCY_CONFLICT,
        /** The lot is expired, recalled, quarantined (or has no expiry date): a hard block, no override exists. */ LOT_BLOCKED,
        /** The chosen lot is not the first-expiring valid lot and no pharmacist authorisation with a reason was given. */ FEFO_OVERRIDE_REQUIRED,
        /** Optimistic concurrency: the record changed since it was read. */ VERSION_CONFLICT,
        /** A resolution that creates no stock and names nothing (a note alone) is refused. */ RESOLUTION_REFUSED,
        /** Opening stock needs an approved, signed count record. */ COUNT_REQUIRED,
        /** W1: a clinical or prescribing control is not configured. */ NOT_CONFIGURED,
        /** W1: an If-Match version that no longer matches (HTTP 412, distinct from the 409 VERSION_CONFLICT of stock records). */ PRECONDITION_FAILED,
        /** W1: a state conflict (for example an order that is not in the required state). */ CONFLICT,
        /** C-14: a medication-safety alert needs the pharmacist's override reason before verification (HTTP 422). */ OVERRIDE_REQUIRED,
        /** C-14: the scanned product barcode is not the product on the prescription line (HTTP 422). */ WRONG_PRODUCT }

    private final Kind kind;

    public StockException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public Kind kind() { return kind; }
}
