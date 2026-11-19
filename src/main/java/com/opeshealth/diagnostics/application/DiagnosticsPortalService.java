package com.opeshealth.diagnostics.application;

import com.opeshealth.diagnostics.application.DiagnosticsException.Kind;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Instant;
import java.util.List;
import java.util.Set;

/**
 * Patient portal: the caller's OWN released results (role patient; scoped by the patient_access portal link, D421). Only RELEASED results are ever returned:
 * a lab order with at least one signed result version (D1053; the latest version is shown) and an imaging study that is completed AND carries a signed final
 * report (D1059). Pending, in-progress, entered-but-unreleased and unsigned results are invisible.
 */
public class DiagnosticsPortalService {
    public static final Set<String> PORTAL_ROLES = Set.of("patient");

    public record LabResult(String id, String accessionNumber, String testName, String testCategory, Instant requestedAt, int versionNo, String kind, Object results,
                            String interpretation, boolean hasCritical, Instant releasedAt) {}
    public record ImagingResult(String id, String studyNumber, String studyType, String bodyPart, Instant orderedAt, String findings, String interpretation, Instant signedAt) {}
    public record Page<T>(List<T> items, String nextCursor) {}

    /** Read port; every statement filters by tenant AND patient explicitly and runs under RLS. */
    public interface Reads {
        Page<LabResult> releasedLab(String tenantId, String patientId, String cursor, int limit);
        Page<ImagingResult> signedImaging(String tenantId, String patientId, String cursor, int limit);
    }

    private final TenantScopedTransactions tx;
    private final Reads reads;
    private final PortalLinks links;

    public DiagnosticsPortalService(TenantScopedTransactions tx, Reads reads, PortalLinks links) { this.tx = tx; this.reads = reads; this.links = links; }

    public void authorize(TenantContext ctx) {
        if (ctx.roles().stream().noneMatch(PORTAL_ROLES::contains)) throw new DiagnosticsException(Kind.FORBIDDEN, "role not permitted");
    }

    public Page<LabResult> labResults(TenantContext ctx, String patientId, String cursor, int limit) {
        authorize(ctx);
        return tx.execute(ctx, () -> { links.requireLinked(ctx, patientId); return reads.releasedLab(ctx.tenantId(), patientId, cursor, bound(limit)); });
    }

    public Page<ImagingResult> imagingResults(TenantContext ctx, String patientId, String cursor, int limit) {
        authorize(ctx);
        return tx.execute(ctx, () -> { links.requireLinked(ctx, patientId); return reads.signedImaging(ctx.tenantId(), patientId, cursor, bound(limit)); });
    }

    private static int bound(int limit) { return Math.max(1, Math.min(limit, 200)); }
}
