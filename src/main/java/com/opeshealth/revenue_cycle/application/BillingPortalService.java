package com.opeshealth.revenue_cycle.application;

import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.util.List;
import java.util.Set;

/**
 * Patient portal (role patient only; scoped by the patient_access portal link, D421). The caller's own issued invoices (drafts are not shown) and the payments recorded against them; amounts are minor units as everywhere in revenue_cycle.
 * Another patient's id (same tenant) answers 404 exactly like an unknown one.
 */
public class BillingPortalService {
    public static final Set<String> PORTAL_ROLES = Set.of("patient");

    public record Invoice(String id, String facilityId, String invoiceNumber, Instant issuedAt, String dueDate, String status, long subtotal, long tax, long discount, long totalAmount, long balanceDue) {}
    public record Payment(String id, String invoiceId, String invoiceNumber, String paymentNumber, long amount, String method, String provider, Instant paidAt) {}
    public record InvoiceLine(int position, String description, int quantity, long unitPrice, long total, String category) {}
    public record InvoiceDetail(String id, String facilityId, String invoiceNumber, Instant issuedAt, String dueDate, String status, long subtotal, long tax, long discount, long totalAmount,
                                long balanceDue, List<InvoiceLine> lines, List<Payment> payments) {
        public static InvoiceDetail of(Invoice i, List<InvoiceLine> lines, List<Payment> payments) {
            return new InvoiceDetail(i.id(), i.facilityId(), i.invoiceNumber(), i.issuedAt(), i.dueDate(), i.status(), i.subtotal(), i.tax(), i.discount(), i.totalAmount(), i.balanceDue(), lines, payments);
        }
    }
    public record Page<T>(List<T> items, String nextCursor) {}

    /** Read port; every statement filters by tenant AND patient explicitly and runs under RLS. */
    public interface Reads {
        java.util.Optional<InvoiceDetail> invoiceDetail(String tenantId, String patientId, String invoiceId);
        Page<Invoice> invoices(String tenantId, String patientId, String cursor, int limit);
        Page<Payment> payments(String tenantId, String patientId, String cursor, int limit);
    }

    private final TenantScopedTransactions tx;
    private final Reads reads;
    private final PortalLinks links;

    public BillingPortalService(TenantScopedTransactions tx, Reads reads, PortalLinks links) { this.tx = tx; this.reads = reads; this.links = links; }

    /** The portal-link port, for the mobile-money initiation in payments.CollectionService. */
    /** One own invoice with its lines and payments; a draft or another patient's invoice is 404. */
    public InvoiceDetail invoice(TenantContext ctx, String patientId, String invoiceId) {
        authorize(ctx);
        return tx.execute(ctx, () -> {
            links.requireLinked(ctx, patientId);
            return reads.invoiceDetail(ctx.tenantId(), patientId, invoiceId).orElseThrow(() -> new RevenueException(RevenueException.Kind.NOT_FOUND, "invoice not found"));
        });
    }

    public PortalLinks links() { return links; }

    public void authorize(TenantContext ctx) {
        if (ctx.roles().stream().noneMatch(PORTAL_ROLES::contains)) throw new RevenueException(RevenueException.Kind.FORBIDDEN, "role not permitted");
    }

    public Page<Invoice> invoices(TenantContext ctx, String patientId, String cursor, int limit) {
        authorize(ctx);
        return tx.execute(ctx, () -> { links.requireLinked(ctx, patientId); return reads.invoices(ctx.tenantId(), patientId, cursor, Math.max(1, Math.min(limit, 200))); });
    }

    public Page<Payment> payments(TenantContext ctx, String patientId, String cursor, int limit) {
        authorize(ctx);
        return tx.execute(ctx, () -> { links.requireLinked(ctx, patientId); return reads.payments(ctx.tenantId(), patientId, cursor, Math.max(1, Math.min(limit, 200))); });
    }
}
