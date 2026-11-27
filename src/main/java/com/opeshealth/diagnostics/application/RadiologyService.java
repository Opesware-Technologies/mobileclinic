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
    /** Only a clinician, who must ALSO be an active radiologist or responsible doctor in the clinic's signer list, can sign a final report (D1058). */
    public static final Set<String> SIGN_ROLES = Set.of("clinician");

    private com.opeshealth.platform.application.W3Gates gates = com.opeshealth.platform.application.W3Gates.ALL_OFF;
    private W3DiagnosticsRepository w3;

    /** Wires the W3 signed-report controls (D1058-D1060). Returns this service. */
    public RadiologyService withControls(com.opeshealth.platform.application.W3Gates gates, W3DiagnosticsRepository w3) {
        this.gates = java.util.Objects.requireNonNull(gates, "gates"); this.w3 = w3;
        return this;
    }

    boolean signedReportsOn(TenantContext ctx) { return w3 != null && gates.isOn(ctx, com.opeshealth.platform.domain.W3Gate.RADIOLOGY_SIGNED_REPORTS); }

    /** Role first, then the tenant gate; the controller calls this before it reads the body. */
    public void requireSigner(TenantContext ctx) {
        requireRole(ctx, SIGN_ROLES);
        gates.require(ctx, com.opeshealth.platform.domain.W3Gate.RADIOLOGY_SIGNED_REPORTS);
    }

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
            String number;
            if (signedReportsOn(ctx)) {                                                  // D1060: RAD-{SITE}-{YYYY}-{NNNNNN}, never invented; cannot collide with an imported number (DB check + unique index)
                String site = w3.siteCode(ctx.tenantId(), pt.facilityId()).orElseThrow(() -> new DiagnosticsException(Kind.NOT_CONFIGURED, "the facility has no site code yet (UNSET); an administrator sets it before imaging orders are accepted"));
                long n = repo.nextSequence(ctx.tenantId(), pt.facilityId(), "radiology_site", year, 1);
                number = "RAD-" + site + "-" + year + "-" + String.format("%06d", n);
                if (w3.studyNumberTaken(ctx.tenantId(), number)) throw new DiagnosticsException(Kind.VERSION_CONFLICT, "study number collision; nothing was written");
            } else {
                long seq = repo.nextSequence(ctx.tenantId(), pt.facilityId(), "radiology", year, start);
                number = "RAD-" + year + "-" + String.format("%03d", seq);
            }
            RadiologyStudy s;
            try {
                s = new RadiologyStudy(UUID.randomUUID().toString(), pt.facilityId(), number, pt.id(), pt.fullName(), type, bodyPart, now, ctx.actorId(),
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
            if (signedReportsOn(ctx)) throw new DiagnosticsException(Kind.INVALID, "with signed reports on, a final report is signed through POST /radiology-studies/{id}/final-report by an authorised radiologist or responsible doctor");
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

    /** The signed final report (D1058): findings and interpretation, signed by an active radiologist or responsible doctor of the clinic's signer list. */
    public RadiologyStudy finalReport(TenantContext ctx, String id, String findings, String interpretation, long ifMatch, String idempotencyKey) {
        requireSigner(ctx);
        if (idempotencyKey == null || idempotencyKey.isBlank()) throw new DiagnosticsException(Kind.INVALID, "Idempotency-Key header is required");
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("radiology-final|" + id + "|" + ifMatch + "|" + findings + "|" + interpretation);
            var prior = idempotency == null ? java.util.Optional.<IdempotencyKeys.Prior>empty() : idempotency.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new DiagnosticsException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return load(ctx, prior.get().resultId(), false);
            }
            RadiologyStudy before = load(ctx, id, true);
            if (before.version() != ifMatch) throw new DiagnosticsException(Kind.PRECONDITION_FAILED, "the study changed (version " + before.version() + ")");
            String kind = w3.activeSignerKind(ctx.tenantId(), java.util.List.of("radiologist", "responsible_doctor"), ctx.actorId())
                    .orElseThrow(() -> new DiagnosticsException(Kind.FORBIDDEN, "only an authorised radiologist or responsible doctor can sign a final report"));
            Instant now = now();
            RadiologyStudy after;
            try {
                after = before.completed(findings, interpretation, ctx.actorId(), now);
            } catch (DiagnosticsValidationException e) {
                throw new DiagnosticsException(Kind.INVALID, e.getMessage());
            }
            if (!repo.saveStudy(ctx.tenantId(), before, after) || !w3.markStudySigned(ctx.tenantId(), id, ctx.actorId(), kind, now)) throw new DiagnosticsException(Kind.VERSION_CONFLICT, "version mismatch");
            events.publish(ctx, after.facilityId(), id, "radiology_study", "diagnostics.radiology_study.completed", "{\"studyId\":\"" + id + "\",\"patientId\":\"" + after.patientId() + "\",\"type\":\"" + after.type().db() + "\",\"signed\":true}");
            audit.record(ctx, after.facilityId(), "UPDATE_LAB_ORDER", id, "Signed final radiology report " + id);
            idempotency.remember(ctx.tenantId(), idempotencyKey, hash, id);
            return load(ctx, id, false);
        });
    }

    /** Source, original legacy source and signature of a study (D1059). */
    public W3DiagnosticsRepository.SignedInfo signature(TenantContext ctx, String id) {
        var a = access.gate(ctx, LabService.IMAGING_READ_ROLES, () -> new DiagnosticsException(DiagnosticsException.Kind.FORBIDDEN, "role not permitted"));
        return tx.execute(ctx, () -> { RadiologyStudy st = load(ctx, id, false); access.check(ctx, a, st.patientId(), st.facilityId(), "radiology_provenance", st.id()); return w3 == null ? new W3DiagnosticsRepository.SignedInfo("native", null, null, null, null) : w3.signedInfo(ctx.tenantId(), id).orElseThrow(); });
    }

    public RadiologyStudy get(TenantContext ctx, String id) {
        var a = access.gate(ctx, LabService.IMAGING_READ_ROLES, () -> new DiagnosticsException(DiagnosticsException.Kind.FORBIDDEN, "role not permitted"));
        return tx.execute(ctx, () -> { RadiologyStudy st = load(ctx, id, false); access.check(ctx, a, st.patientId(), st.facilityId(), "radiology_study", st.id()); return st; });
    }

    private com.opeshealth.platform.application.access.ClinicalAccessPolicy access = com.opeshealth.platform.application.access.ClinicalAccessPolicy.ROUTINE_ONLY;
    public RadiologyService withClinicalAccess(com.opeshealth.platform.application.access.ClinicalAccessPolicy p) { this.access = java.util.Objects.requireNonNull(p, "access"); return this; }

    public Page<RadiologyStudy> list(TenantContext ctx, String patientId, RadiologyStudy.Status status, String cursor, int limit) {
        if (patientId == null || patientId.isBlank()) access.routineOnly(ctx, LabService.IMAGING_READ_ROLES, () -> new DiagnosticsException(DiagnosticsException.Kind.FORBIDDEN, "role not permitted"));
        else {
            var a = access.gate(ctx, LabService.IMAGING_READ_ROLES, () -> new DiagnosticsException(DiagnosticsException.Kind.FORBIDDEN, "role not permitted"));
            if (a != com.opeshealth.platform.application.access.ClinicalAccessPolicy.Access.ROUTINE) {
                var pt = patients.find(ctx, patientId).orElseThrow(() -> new DiagnosticsException(Kind.NOT_FOUND, "patient not found"));
                if (!ctx.canAccessFacility(pt.facilityId())) throw new DiagnosticsException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
                access.check(ctx, a, patientId, pt.facilityId(), "radiology_study_list", patientId);
            }
        }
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
