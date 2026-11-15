package com.opeshealth.diagnostics.application;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.diagnostics.application.DiagnosticsException.Kind;
import com.opeshealth.diagnostics.application.DiagnosticsRepository.Page;
import com.opeshealth.diagnostics.domain.LabOrder.DiagnosticsValidationException;
import com.opeshealth.diagnostics.domain.RadiologyStudy;
import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Set;
import java.util.UUID;

/** Radiology studies (checklist 14; BR-013): order and complete (findings + interpretation), as TypeScript orderRadiology / updateRadiologyStudy. Study numbers from an atomic counter (TypeScript: array length + 41). */
public class RadiologyService {
    /** Tenant audit trail (D250); wired by the module configuration, {@link AuditRecorder#NONE} only where a test builds the service by hand. */
    private AuditRecorder audit = AuditRecorder.NONE;

    /** Wires the audit trail (D250). Returns this service. */
    public RadiologyService withAudit(AuditRecorder audit) {
        this.audit = java.util.Objects.requireNonNull(audit, "audit");
        return this;
    }

    public static final long DEFAULT_STUDY_START = 41;

    private final TenantScopedTransactions tx;
    private final DiagnosticsRepository repo;
    private final PatientDirectory patients;
    private final DiagnosticsEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private final long start;

    public RadiologyService(TenantScopedTransactions tx, DiagnosticsRepository repo, PatientDirectory patients, DiagnosticsEvents events, IdempotencyKeys idempotency, Clock clock, long start) {
        this.tx = tx; this.repo = repo; this.patients = patients; this.events = events; this.idempotency = idempotency; this.clock = clock; this.start = start;
    }

    public RadiologyStudy order(TenantContext ctx, String patientId, RadiologyStudy.Type type, String bodyPart, String idempotencyKey) {
        requireRole(ctx, LabService.ORDER_ROLES);
        return tx.execute(ctx, () -> {
            String hash = null;
            if (idempotencyKey != null && idempotency != null) {
                hash = IdempotencyKeys.sha256("radiology|" + patientId + "|" + type + "|" + bodyPart);
                var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw new DiagnosticsException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    { var replayed = repo.findStudy(ctx.tenantId(), prior.get().resultId(), false).orElseThrow(); if (!ctx.canAccessFacility(replayed.facilityId())) throw new DiagnosticsException(Kind.FACILITY_FORBIDDEN, "facility not allowed"); return replayed; }   // D521: replay re-checks facility access
                }
            }
            PatientSummary pt = patients.find(ctx, patientId).orElseThrow(() -> new DiagnosticsException(Kind.NOT_FOUND, "patient not found"));
            Instant now = now();
            int year = now.atZone(ZoneOffset.UTC).getYear();
            long seq = repo.nextSequence(ctx.tenantId(), pt.facilityId(), "radiology", year, start);
            RadiologyStudy s;
            try {
                s = new RadiologyStudy(UUID.randomUUID().toString(), pt.facilityId(), "RAD-" + year + "-" + String.format("%03d", seq), pt.id(), pt.fullName(), type, bodyPart, now, ctx.actorId(),
                        RadiologyStudy.Status.ORDERED, null, null, null, null, 1);
            } catch (DiagnosticsValidationException e) {
                throw new DiagnosticsException(Kind.INVALID, e.getMessage());
            }
            repo.insertStudy(ctx.tenantId(), s);
            events.publish(ctx, s.facilityId(), s.id(), "radiology_study", "diagnostics.radiology_study.ordered", "{\"studyId\":\"" + s.id() + "\",\"studyNumber\":\"" + s.studyNumber() + "\",\"patientId\":\"" + pt.id() + "\",\"type\":\"" + s.type().db() + "\",\"bodyPart\":\"" + com.opeshealth.platform.application.JsonText.esc(s.bodyPart()) + "\"}");
            audit.record(ctx, s.facilityId(), "CREATE_LAB_ORDER", s.id(), "Ordered radiology study " + s.id());
            if (hash != null) idempotency.remember(ctx.tenantId(), idempotencyKey, hash, s.id());
            return s;
        });
    }

    public RadiologyStudy complete(TenantContext ctx, String id, String findings, String interpretation) {
        requireRole(ctx, LabService.IMAGING_REPORT_ROLES);
        return tx.execute(ctx, () -> {
            RadiologyStudy before = load(ctx, id, true);
            RadiologyStudy after;
            try {
                after = before.completed(findings, interpretation, ctx.actorId(), now());
            } catch (DiagnosticsValidationException e) {
                throw new DiagnosticsException(Kind.INVALID, e.getMessage());
            }
            if (!repo.saveStudy(ctx.tenantId(), before, after)) throw new DiagnosticsException(Kind.VERSION_CONFLICT, "version mismatch");
            events.publish(ctx, after.facilityId(), id, "radiology_study", "diagnostics.radiology_study.completed", "{\"studyId\":\"" + id + "\",\"patientId\":\"" + after.patientId() + "\",\"type\":\"" + after.type().db() + "\",\"bodyPart\":\"" + com.opeshealth.platform.application.JsonText.esc(after.bodyPart()) + "\"}");
            audit.record(ctx, after.facilityId(), "UPDATE_LAB_ORDER", id, "Verified radiology report " + id);
            return load(ctx, id, false);
        });
    }

    public RadiologyStudy get(TenantContext ctx, String id) {
        requireRole(ctx, LabService.IMAGING_READ_ROLES);
        return tx.execute(ctx, () -> load(ctx, id, false));
    }

    public Page<RadiologyStudy> list(TenantContext ctx, String patientId, RadiologyStudy.Status status, String cursor, int limit) {
        requireRole(ctx, LabService.IMAGING_READ_ROLES);
        int l = Math.max(1, Math.min(limit, 200));
        return tx.execute(ctx, () -> repo.studies(ctx.tenantId(), patientId, status, ctx.allowedFacilityIds(), cursor, l));
    }

    private RadiologyStudy load(TenantContext ctx, String id, boolean forUpdate) {
        RadiologyStudy s = repo.findStudy(ctx.tenantId(), id, forUpdate).orElseThrow(() -> new DiagnosticsException(Kind.NOT_FOUND, "radiology study not found"));
        if (!ctx.canAccessFacility(s.facilityId())) throw new DiagnosticsException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        return s;
    }

    private Instant now() { return Instant.now(clock).truncatedTo(java.time.temporal.ChronoUnit.MICROS); }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new DiagnosticsException(Kind.FORBIDDEN, "role not permitted");
    }
}
