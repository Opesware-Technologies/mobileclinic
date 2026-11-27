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

    /** One released observation; refLow/refHigh are parsed from a numeric "low - high" reference range, otherwise null (referenceRange keeps the text). */
    public record Observation(String name, String value, String unit, String referenceRange, java.math.BigDecimal refLow, java.math.BigDecimal refHigh, String flag) {}
    /** {@code note} is the clinician's released interpretation of the signed version; {@code seen} is the patient's own read receipt. */
    public record LabResult(String id, String accessionNumber, String testName, String testCategory, Instant requestedAt, int versionNo, String kind, List<Observation> observations,
                            String note, boolean hasCritical, Instant releasedAt, boolean seen, Instant seenAt) {}
    public record ImagingResult(String id, String studyNumber, String studyType, String bodyPart, Instant orderedAt, String findings, String note, Instant signedAt, boolean seen, Instant seenAt) {}
    public record Seen(String resultId, String kind, Instant seenAt) {}
    public record Page<T>(List<T> items, String nextCursor) {}

    /** Read port; every statement filters by tenant AND patient explicitly and runs under RLS. */
    public interface Reads {
        Page<LabResult> releasedLab(String tenantId, String patientId, String cursor, int limit);
        Page<ImagingResult> signedImaging(String tenantId, String patientId, String cursor, int limit);
        /** true when the result is RELEASED and belongs to the patient (lab: signed version; imaging: completed + signed). */
        boolean releasedFor(String tenantId, String patientId, String kind, String resultId);
        /** Insert-only receipt; returns the (first) seen time. */
        Instant markSeen(String tenantId, String patientId, String kind, String resultId, String actor, Instant at);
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

    /** The patient records that they opened a released result (idempotent: the first time is kept). Unreleased or foreign results are 404. */
    public Seen markSeen(TenantContext ctx, String patientId, String kind, String resultId) {
        authorize(ctx);
        return tx.execute(ctx, () -> {
            links.requireLinked(ctx, patientId);
            if (!reads.releasedFor(ctx.tenantId(), patientId, kind, resultId)) throw new DiagnosticsException(Kind.NOT_FOUND, "result not found");
            return new Seen(resultId, kind, reads.markSeen(ctx.tenantId(), patientId, kind, resultId, ctx.actorId(), Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS)));
        });
    }

    /**
     * For another module's portal flow (care-plan Health Chat share): true only when the caller holds role patient, is linked to the patient, and the result is
     * RELEASED and the patient's own. Joins the caller's transaction; kind is lab or imaging.
     */
    public boolean isReleasedForLinkedPatient(TenantContext ctx, String patientId, String kind, String resultId) {
        authorize(ctx);
        links.requireLinked(ctx, patientId);
        return reads.releasedFor(ctx.tenantId(), patientId, kind, resultId);
    }

    private static int bound(int limit) { return Math.max(1, Math.min(limit, 200)); }
}
