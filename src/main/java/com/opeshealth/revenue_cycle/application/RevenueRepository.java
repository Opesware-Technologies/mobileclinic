package com.opeshealth.revenue_cycle.application;

import com.opeshealth.revenue_cycle.domain.Billing.*;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Port; every method runs inside the service's tenant-scoped transaction (RLS binds the tenant). */
public interface RevenueRepository {
    /** Clinic-entered reconciliation of one payment against the merchant statement; status is null while unreconciled. */
    record Reconciliation(String paymentId, String status, String statementReference, String note, java.time.Instant reconciledAt, String reconciledBy) {}
    record Page<T>(List<T> items, String nextCursor) {}

    /** Atomically returns the current value and increments it; initialises at {@code start}. */
    long nextSequence(String tenantId, String facilityId, String name, int year, long start);

    /** Raises the counter so the next generated number is at least {@code nextValue} (never lowers it); used after importing legacy numbers. */
    void ensureSequenceAtLeast(String tenantId, String facilityId, String name, int year, long nextValue);
    boolean invoiceNumberTaken(String tenantId, String facilityId, String number);
    boolean paymentNumberTaken(String tenantId, String facilityId, String number);

    void insertInvoice(String tenantId, Invoice i);
    Optional<Invoice> findInvoice(String tenantId, String id, boolean forUpdate);
    /** Persists status + balance and bumps the version; false = version mismatch. */
    boolean saveInvoice(String tenantId, Invoice before, Invoice after);
    Page<Invoice> invoices(String tenantId, String patientId, Status status, Set<String> facilityScope, String cursor, int limit);

    /** The latest invoice of the patient at the facility that can still take lines (draft, unpaid or partial). */
    Optional<Invoice> findOpenInvoice(String tenantId, String patientId, String facilityId, boolean forUpdate);
    /** Persists the new totals and inserts the one new line (the last of {@code after}); false = version mismatch. */
    boolean appendLine(String tenantId, Invoice before, Invoice after);
    /**
     * Prices line {@code position} (unpriced -> priced, D764): persists the new totals and the line, and records who priced it and when, in one step; false = version mismatch.
     */
    boolean priceLine(String tenantId, Invoice before, Invoice after, int position, String actor, java.time.Instant at);
    /** The unit price a line was priced at, if it was priced through {@link #priceLine}. */
    Optional<Long> linePricedAt(String tenantId, String invoiceId, int position);
    /** Records which tariff version and approval priced line {@code position} (insert-only; read back into the invoice's pricing snapshot). */
    void insertLineTariffRef(String tenantId, String invoiceId, int position, String tariffId, long tariffVersion, String approvalId, long standardPriceXaf, boolean taxExempt);
    boolean chargePosted(String tenantId, String sourceKey);
    void insertChargePosting(String tenantId, String sourceKey, String facilityId, String patientId, String invoiceId, int position, String kind, boolean unpriced, java.time.Instant at);

    void insertPayment(String tenantId, Payment p);
    Optional<Payment> findPayment(String tenantId, String id);
    Page<Payment> payments(String tenantId, String invoiceId, Set<String> facilityScope, String cursor, int limit);
    Optional<Reconciliation> findReconciliation(String tenantId, String paymentId);
    void saveReconciliation(String tenantId, String paymentId, String facilityId, Reconciliation r);
    boolean referenceUsed(String tenantId, Method method, String provider, String reference);
}
