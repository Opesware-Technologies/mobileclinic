package com.opeshealth.revenue_cycle.application;

import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.revenue_cycle.domain.Billing.Invoice;
import com.opeshealth.revenue_cycle.domain.Billing.Line;
import java.util.Set;

/**
 * Role-based read projection for finance-only readers (HIPAA "minimum necessary", segregation of duties). The accountant posts, reconciles and approves money; it needs amounts,
 * dates, payer, status, document numbers and the patient's display id, but not clinical detail or the patient's name. A reader that also holds a role with a clinical or front-desk
 * duty (admin, saas_admin, clinician, cashier) keeps the full view: the union of a multi-role user's permissions applies.
 */
public final class FinanceProjection {
    private FinanceProjection() {}

    /** Roles whose duties need the full billing view (names, line descriptions, diagnoses on claims). */
    public static final Set<String> FULL_VIEW_ROLES = Set.of("admin", "saas_admin", "clinician", "cashier");

    /** True when the caller reads billing data ONLY as finance (accountant without any full-view role). */
    public static boolean financeOnly(TenantContext ctx) {
        return ctx.roles().contains("accountant") && ctx.roles().stream().noneMatch(FULL_VIEW_ROLES::contains);
    }

    /**
     * Invoice for a finance-only reader: the patient's name is withheld (the patient id stays as the display id); a line keeps its tariff code and name (the tariff description) and
     * a free-text line (no tariff code, which may carry clinical content) is shown by its billing category only. Every amount, date, status and number is unchanged.
     */
    public static Invoice forFinance(Invoice i) {
        var lines = i.lines().stream().map(l -> l.tariffCode() != null ? l
                : new Line(l.category().db(), l.quantity(), l.unitPrice(), l.category(), l.unpriced(), null, l.sourceKey())).toList();
        return new Invoice(i.id(), i.facilityId(), i.invoiceNumber(), i.patientId(), null, i.issuedAt(), i.dueDate(), i.status(), lines, i.subtotal(), i.tax(), i.discount(), i.totalAmount(),
                i.balanceDue(), i.insurancePolicyId(), i.createdByActor(), i.version());
    }

    /** Invoice as the caller may see it. */
    public static Invoice project(TenantContext ctx, Invoice i) { return financeOnly(ctx) ? forFinance(i) : i; }

    /** Claim for a finance-only reader: diagnoses withheld (JSON null); items keep tariff code, name, quantity and amounts. */
    public static ClaimService.Claim project(TenantContext ctx, ClaimService.Claim c) {
        if (!financeOnly(ctx)) return c;
        return new ClaimService.Claim(c.id(), c.facilityId(), c.claimNumber(), c.patientId(), c.invoiceId(), c.status(), c.type(), c.use(), c.priority(), c.insurerName(), c.policyId(), c.totalXaf(),
                "null", c.itemsJson(), c.createdBy(), c.createdAt(), c.version());
    }
}
