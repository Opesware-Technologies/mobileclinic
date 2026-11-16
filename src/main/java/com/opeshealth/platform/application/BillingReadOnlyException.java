package com.opeshealth.platform.application;

/** The tenant's platform billing is past its contract grace period and the contract says read-only. Never raised for care routes or reads. */
public class BillingReadOnlyException extends RuntimeException {
    public BillingReadOnlyException() { super("the organisation's platform billing is past its grace period and the contract is read-only; contact the platform operator. Emergency care and existing records are not affected"); }
}
