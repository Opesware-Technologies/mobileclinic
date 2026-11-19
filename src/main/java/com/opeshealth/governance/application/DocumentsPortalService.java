package com.opeshealth.governance.application;

import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.util.List;
import java.util.Set;

/**
 * Patient portal (role patient only; scoped by the patient_access portal link, D421). The caller's own generated documents that are not voided, each with its verification code (the public verification path checks it).
 * Another patient's id (same tenant) answers 404 exactly like an unknown one.
 */
public class DocumentsPortalService {
    public static final Set<String> PORTAL_ROLES = Set.of("patient");

    public record Document(String id, String templateType, String title, String issuedDate, String facilityName, String clinicianName, String verificationCode, Instant createdAt) {}
    public record Page<T>(List<T> items, String nextCursor) {}

    /** Read port; every statement filters by tenant AND patient explicitly and runs under RLS. */
    public interface Reads {
        Page<Document> documents(String tenantId, String patientId, String cursor, int limit);
    }

    private final TenantScopedTransactions tx;
    private final Reads reads;
    private final PortalLinks links;

    public DocumentsPortalService(TenantScopedTransactions tx, Reads reads, PortalLinks links) { this.tx = tx; this.reads = reads; this.links = links; }

    public void authorize(TenantContext ctx) {
        if (ctx.roles().stream().noneMatch(PORTAL_ROLES::contains)) throw new GovernanceException(GovernanceException.Kind.FORBIDDEN, "role not permitted");
    }

    public Page<Document> documents(TenantContext ctx, String patientId, String cursor, int limit) {
        authorize(ctx);
        return tx.execute(ctx, () -> { links.requireLinked(ctx, patientId); return reads.documents(ctx.tenantId(), patientId, cursor, Math.max(1, Math.min(limit, 200))); });
    }
}
