package com.opeshealth.revenue_cycle.application;

import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.revenue_cycle.application.payments.CollectionService;
import com.opeshealth.revenue_cycle.domain.Billing.Category;
import com.opeshealth.revenue_cycle.domain.Billing.Line;
import com.opeshealth.revenue_cycle.domain.Billing.Status;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Public application API for care-plan subscriptions (module care_plans): issues the subscription invoice and starts the patient's mobile-money collection through
 * the existing {@link CollectionService#requestForPatient} (own invoice only, registered phone only, pending until the provider callback confirms). No new payment path.
 *
 * <p>The invoice is issued under a narrow system context (actor {@code system:care-plans}, role admin) because a patient may not create invoices; the caller
 * (care_plans) has already checked the portal link and the subscription, and the amount is the facility's configured offering price, never a client value.
 */
public class CarePlanBilling {
    public static final String SYSTEM_ACTOR = "system:care-plans";
    public record Payment(String collectionId, String invoiceId, long amount, String status, String paymentUrl) {}

    private final BillingService billing;
    private final RevenueRepository repo;
    private final Supplier<CollectionService> collections;
    private final PortalLinks links;

    public CarePlanBilling(BillingService billing, RevenueRepository repo, Supplier<CollectionService> collections, PortalLinks links) {
        this.billing = billing; this.repo = repo; this.collections = collections; this.links = links;
    }

    /** Issues (idempotently on {@code key}) an unpaid invoice of one line for the subscription period. Joins the caller's transaction. */
    public String issueInvoice(TenantContext ctx, String patientId, String description, long amountXaf, LocalDate dueDate, String key) {
        TenantContext sys = new TenantContext(ctx.tenantId(), Set.of(TenantContext.ALL_FACILITIES), SYSTEM_ACTOR, Set.of("admin"), false);
        var inv = billing.createInvoice(sys, new BillingService.InvoiceInput(patientId, dueDate, Status.UNPAID, List.of(new Line(description, 1, amountXaf, Category.CONSULTATION)), 0, 0, null), key);
        return inv.id();
    }

    /** Invoice status (unpaid, partial, paid, void) or empty when it does not exist. Joins the caller's transaction. */
    public Optional<String> invoiceStatus(TenantContext ctx, String invoiceId) {
        return repo.findInvoice(ctx.tenantId(), invoiceId, false).map(i -> i.status().db());
    }

    /** Starts the patient's mobile-money collection for its own invoice; same rules and idempotency as the portal payment endpoint. */
    public Payment pay(TenantContext ctx, String patientId, String invoiceId, long amount, String provider, String payerPhone, String key) {
        CollectionService svc = collections.get();
        if (svc == null) throw new RevenueException(RevenueException.Kind.NOT_FOUND, "mobile money is not configured");
        var c = svc.requestForPatient(ctx, patientId, invoiceId, amount, provider, payerPhone, key, links);
        return new Payment(c.id(), c.invoiceId(), c.amount(), c.status(), c.paymentUrl());
    }
}
