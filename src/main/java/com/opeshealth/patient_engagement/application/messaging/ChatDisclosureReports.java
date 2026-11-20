package com.opeshealth.patient_engagement.application.messaging;

import com.opeshealth.patient_engagement.application.EngagementException;
import com.opeshealth.patient_engagement.application.EngagementException.Kind;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.util.Set;

/**
 * Public read API of the Health Chat disclosure log for reports (governance: GET /api/v1/governance/disclosures...) and the patient's own view.
 * Reports: admin and auditor, within the caller's facilities. The patient view carries no staff ids (role, facility, time, purpose code, resolution only).
 */
public class ChatDisclosureReports {
    public static final Set<String> REPORT_ROLES = Set.of("admin", "auditor");
    public static final Set<String> STATUSES = Set.of("open", "resolved", "not_needed");

    private final TenantScopedTransactions tx;
    private final ChatDisclosures store;

    public ChatDisclosureReports(TenantScopedTransactions tx, ChatDisclosures store) { this.tx = tx; this.store = store; }

    public void requireReportRole(TenantContext ctx) {
        if (ctx.roles().stream().noneMatch(REPORT_ROLES::contains)) throw new EngagementException(Kind.FORBIDDEN, "role not permitted");
    }

    public ChatDisclosures.Page page(TenantContext ctx, ChatDisclosures.Filter f, String cursor, int limit) {
        requireReportRole(ctx);
        if (f.status() != null && !STATUSES.contains(f.status())) throw new EngagementException(Kind.INVALID, "status must be open, resolved or not_needed");
        if (f.purposeCode() != null && !f.purposeCode().matches("[a-z_]{2,40}")) throw new EngagementException(Kind.INVALID, "invalid purpose");
        Set<String> scope = ctx.allowedFacilityIds().contains(TenantContext.ALL_FACILITIES) ? null : ctx.allowedFacilityIds();
        var scoped = new ChatDisclosures.Filter(f.from(), f.to(), f.discloserActor(), f.recipientActor(), f.practitioner(), f.patientId(), f.purposeCode(), f.status(), scope);
        try {
            return tx.execute(ctx, () -> store.page(ctx.tenantId(), scoped, cursor, Math.max(1, Math.min(limit, 1000))));
        } catch (IllegalArgumentException e) {
            throw new EngagementException(Kind.INVALID, "invalid cursor");
        }
    }

    /** The patient's own shares (the caller has already been checked as linked to {@code patientId} by the portal). */
    public ChatDisclosures.Page forPatientPortal(TenantContext ctx, String patientId, String cursor, int limit) {
        try {
            return tx.execute(ctx, () -> store.page(ctx.tenantId(), new ChatDisclosures.Filter(null, null, null, null, null, patientId, null, null, null), cursor, Math.max(1, Math.min(limit, 100))));
        } catch (IllegalArgumentException e) {
            throw new EngagementException(Kind.INVALID, "invalid cursor");
        }
    }
}
