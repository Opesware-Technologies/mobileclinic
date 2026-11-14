package com.opeshealth.revenue_cycle.application;

import com.opeshealth.revenue_cycle.domain.Billing.*;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/** Port; every method runs inside the service's tenant-scoped transaction (RLS binds the tenant). */
public interface RevenueRepository {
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

    void insertPayment(String tenantId, Payment p);
    Optional<Payment> findPayment(String tenantId, String id);
    Page<Payment> payments(String tenantId, String invoiceId, Set<String> facilityScope, String cursor, int limit);
    boolean referenceUsed(String tenantId, Method method, String provider, String reference);
}
