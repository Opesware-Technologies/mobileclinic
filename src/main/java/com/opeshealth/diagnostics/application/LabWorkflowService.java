package com.opeshealth.diagnostics.application;

import com.opeshealth.diagnostics.application.DiagnosticsException.Kind;
import com.opeshealth.diagnostics.application.W3DiagnosticsRepository.Escalation;
import com.opeshealth.diagnostics.application.W3DiagnosticsRepository.ResultVersion;
import com.opeshealth.diagnostics.domain.LabOrder;
import com.opeshealth.diagnostics.domain.LabOrder.DiagnosticsValidationException;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.W3Gates;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.platform.domain.W3Gate;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Laboratory release, corrections and critical-result escalation (W3 Q-C11, D1052-D1055), all behind the per-tenant gate {@code lab_release_workflow}
 * (default OFF => 403 FEATURE_NOT_ENABLED).
 * <ul>
 * <li>Release: a person who is an active {@code lab_verifier} (clinic data) releases entered results. Unless the clinic turned separation off, the verifier
 * cannot be the person who entered them. The first release writes result version 1; the order is then completed.</li>
 * <li>Correction or addendum: a NEW signed version with a mandatory reason; the earlier versions are kept and readable, never overwritten.</li>
 * <li>Critical escalation: who was called, by what means, when, and whether the read-back was confirmed. An internal event is not an escalation.</li>
 * </ul>
 * Role first, then the gate, then the body; If-Match and Idempotency-Key on every write; each step is audited (ids only, no clinical content).
 */
public class LabWorkflowService {
    public static final Set<String> WORK_ROLES = Set.of("lab_technician", "clinician");

    public record CorrectionInput(String kind, String reason, List<LabOrder.Result> results, String interpretation) {}
    public record EscalationInput(String calledPersonName, String calledPersonRole, String method, Instant calledAt, Boolean readBackConfirmed, String note) {}
    public record WorkflowState(String releaseState, int resultVersion, boolean hasCritical, boolean criticalAcknowledged, boolean accessionLegacy) {}

    private final TenantScopedTransactions tx;
    private final DiagnosticsRepository repo;
    private final W3DiagnosticsRepository w3;
    private final LabService labs;
    private final DiagnosticsEvents events;
    private final IdempotencyKeys idempotency;
    private final W3Gates gates;
    private final Clock clock;
    private AuditRecorder audit = AuditRecorder.NONE;

    public LabWorkflowService(TenantScopedTransactions tx, DiagnosticsRepository repo, W3DiagnosticsRepository w3, LabService labs, DiagnosticsEvents events, IdempotencyKeys idempotency, W3Gates gates, Clock clock) {
        this.tx = tx; this.repo = repo; this.w3 = w3; this.labs = labs; this.events = events; this.idempotency = idempotency; this.gates = gates; this.clock = clock;
    }

    public LabWorkflowService withAudit(AuditRecorder a) { this.audit = java.util.Objects.requireNonNull(a, "audit"); return this; }

    /** Role gate for a write, then the tenant gate. Controllers call this BEFORE reading the body. */
    public void requireWriter(TenantContext ctx) {
        requireRole(ctx, WORK_ROLES);
        gates.require(ctx, W3Gate.LAB_RELEASE_WORKFLOW);
    }

    /** feat/rbac-tightening: the reader check through the clinical access policy (admin only via break-glass), then the tenant gate. */
    private com.opeshealth.platform.application.access.ClinicalAccessPolicy.Access readerAccess(TenantContext ctx) {
        var a = labs.clinicalAccess().gate(ctx, LabService.LAB_READ_ROLES, () -> new DiagnosticsException(DiagnosticsException.Kind.FORBIDDEN, "role not permitted"));
        gates.require(ctx, W3Gate.LAB_RELEASE_WORKFLOW);
        return a;
    }

    public void requireReader(TenantContext ctx) {
        requireRole(ctx, LabService.LAB_READ_ROLES);
        gates.require(ctx, W3Gate.LAB_RELEASE_WORKFLOW);
    }

    public LabOrder release(TenantContext ctx, String id, long ifMatch, String idempotencyKey) {
        requireWriter(ctx);
        requireKey(idempotencyKey);
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("lab-release|" + id + "|" + ifMatch);
            var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new DiagnosticsException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return load(ctx, prior.get().resultId(), false);
            }
            LabOrder before = load(ctx, id, true);
            if (before.version() != ifMatch) throw new DiagnosticsException(Kind.PRECONDITION_FAILED, "the order changed (version " + before.version() + ")");
            if (!w3.activeSigner(ctx.tenantId(), "lab_verifier", ctx.actorId())) throw new DiagnosticsException(Kind.FORBIDDEN, "only an authorised lab verifier can release results");
            boolean separate = w3.setting(ctx.tenantId()).map(W3DiagnosticsRepository.Setting::requireSeparateVerifier).orElse(true);
            if (separate && ctx.actorId().equals(before.performedByActor())) throw new DiagnosticsException(Kind.FORBIDDEN, "the person who entered the results cannot release them (separation of duties)");
            Instant now = now();
            LabOrder after = transition(() -> before.released(ctx.actorId(), now));
            if (!repo.saveLab(ctx.tenantId(), before, after)) throw new DiagnosticsException(Kind.VERSION_CONFLICT, "version mismatch");
            w3.insertVersion(ctx.tenantId(), after.facilityId(), new ResultVersion(id, 1, "original", W3Json.results(after.results()), after.interpretation(), null, after.hasCritical(), ctx.actorId(), now));
            events.publish(ctx, after.facilityId(), id, "lab_order", "diagnostics.lab_result.released", "{\"labOrderId\":\"" + id + "\",\"accession\":\"" + after.accessionNumber() + "\",\"critical\":" + after.hasCritical() + "}");
            audit.record(ctx, after.facilityId(), "UPDATE_LAB_ORDER", id, "Released lab results of lab order " + id);
            idempotency.remember(ctx.tenantId(), idempotencyKey, hash, id);
            return load(ctx, id, false);
        });
    }

    /** A correction (replacement values) or an addendum (a signed comment) of a RELEASED order, as a new signed version. */
    public LabOrder correct(TenantContext ctx, String id, CorrectionInput in, long ifMatch, String idempotencyKey) {
        requireWriter(ctx);
        requireKey(idempotencyKey);
        String kind = in.kind() == null ? "correction" : in.kind();
        if (!kind.equals("correction") && !kind.equals("addendum")) throw new DiagnosticsException(Kind.INVALID, "kind must be correction or addendum");
        if (in.reason() == null || in.reason().isBlank() || in.reason().length() > 1000) throw new DiagnosticsException(Kind.INVALID, "a reason (1000 characters at most) is required");
        if (kind.equals("correction") && (in.results() == null || in.results().isEmpty())) throw new DiagnosticsException(Kind.INVALID, "a correction needs the complete corrected results");
        if (kind.equals("addendum") && (in.interpretation() == null || in.interpretation().isBlank())) throw new DiagnosticsException(Kind.INVALID, "an addendum needs its text in interpretation");
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("lab-correct|" + id + "|" + ifMatch + "|" + kind + "|" + in.reason() + "|" + in.results() + "|" + in.interpretation());
            var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new DiagnosticsException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return load(ctx, prior.get().resultId(), false);
            }
            LabOrder cur = load(ctx, id, true);
            if (cur.status() != LabOrder.Status.COMPLETED || cur.verifiedByActor() == null) throw new DiagnosticsException(Kind.INVALID, "only a released order can be corrected");
            if (cur.version() != ifMatch) throw new DiagnosticsException(Kind.PRECONDITION_FAILED, "the order changed (version " + cur.version() + ")");
            if (!w3.activeSigner(ctx.tenantId(), "lab_verifier", ctx.actorId())) throw new DiagnosticsException(Kind.FORBIDDEN, "only an authorised lab verifier can sign a correction");
            int latest = w3.latestVersionNo(ctx.tenantId(), id);
            if (latest < 1) throw new DiagnosticsException(Kind.INVALID, "this order was completed before the release workflow; it has no signed result version to correct");
            List<LabOrder.Result> results = kind.equals("correction") ? labs.withClinicCriticalLimits(ctx, cur, in.results()) : List.of();
            boolean critical = kind.equals("correction") ? results.stream().anyMatch(r -> r.flag() == LabOrder.Flag.CRITICAL) : cur.hasCritical();
            Instant now = now();
            w3.insertVersion(ctx.tenantId(), cur.facilityId(), new ResultVersion(id, latest + 1, kind, W3Json.results(results), kind.equals("addendum") ? in.interpretation().trim() : blank(in.interpretation()), in.reason().trim(), critical, ctx.actorId(), now));
            if (!repo.touchLab(ctx.tenantId(), id, cur.version())) throw new DiagnosticsException(Kind.VERSION_CONFLICT, "version mismatch");
            events.publish(ctx, cur.facilityId(), id, "lab_order", "diagnostics.lab_result.corrected", "{\"labOrderId\":\"" + id + "\",\"versionNo\":" + (latest + 1) + ",\"kind\":\"" + kind + "\"}");
            audit.record(ctx, cur.facilityId(), "UPDATE_LAB_ORDER", id, "Signed " + kind + " version " + (latest + 1) + " of lab order " + id);
            idempotency.remember(ctx.tenantId(), idempotencyKey, hash, id);
            return load(ctx, id, false);
        });
    }

    public List<ResultVersion> versions(TenantContext ctx, String id) {
        var a = readerAccess(ctx);
        return tx.execute(ctx, () -> { LabOrder o = load(ctx, id, false); labs.clinicalAccess().check(ctx, a, o.patientId(), o.facilityId(), "lab_result_versions", o.id()); return w3.versions(ctx.tenantId(), id); });
    }

    public Escalation escalate(TenantContext ctx, String id, EscalationInput in, String idempotencyKey) {
        requireWriter(ctx);
        requireKey(idempotencyKey);
        if (in.calledPersonName() == null || in.calledPersonName().isBlank() || in.calledPersonName().length() > 200) throw new DiagnosticsException(Kind.INVALID, "calledPersonName is required (who was called)");
        if (in.calledPersonRole() == null || in.calledPersonRole().isBlank() || in.calledPersonRole().length() > 100) throw new DiagnosticsException(Kind.INVALID, "calledPersonRole is required");
        if (in.method() == null || !Set.of("telephone", "in_person", "secure_message").contains(in.method())) throw new DiagnosticsException(Kind.INVALID, "method must be telephone, in_person or secure_message");
        if (in.calledAt() == null) throw new DiagnosticsException(Kind.INVALID, "calledAt is required");
        if (in.readBackConfirmed() == null) throw new DiagnosticsException(Kind.INVALID, "readBackConfirmed is required (true only when the recipient read the result back)");
        if (in.note() != null && in.note().length() > 1000) throw new DiagnosticsException(Kind.INVALID, "note is too long");
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("lab-escalation|" + id + "|" + in);
            var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new DiagnosticsException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                load(ctx, id, false);                                                                   // replay re-checks facility access (D521)
                return w3.escalations(ctx.tenantId(), id).stream().filter(e -> e.id().equals(prior.get().resultId())).findFirst().orElseThrow();
            }
            LabOrder o = load(ctx, id, false);
            var versions = w3.versions(ctx.tenantId(), id);
            int latest = versions.size();
            boolean critical = versions.isEmpty() ? o.hasCritical() : versions.get(latest - 1).hasCritical();
            if (!critical) throw new DiagnosticsException(Kind.INVALID, "the order has no critical result");
            Instant now = now();
            if (in.calledAt().isAfter(now.plus(5, ChronoUnit.MINUTES))) throw new DiagnosticsException(Kind.INVALID, "calledAt is in the future");
            Escalation e = new Escalation(UUID.randomUUID().toString(), id, Math.max(1, latest), ctx.actorId(), in.calledPersonName().trim(), in.calledPersonRole().trim(), in.method(), in.calledAt(),
                    in.readBackConfirmed(), blank(in.note()), now);
            w3.insertEscalation(ctx.tenantId(), o.facilityId(), e);
            events.publish(ctx, o.facilityId(), id, "lab_order", "diagnostics.lab_result.critical_escalated", "{\"labOrderId\":\"" + id + "\",\"escalationId\":\"" + e.id() + "\",\"readBackConfirmed\":" + e.readBackConfirmed() + "}");
            audit.record(ctx, o.facilityId(), "UPDATE_LAB_ORDER", id, "Recorded critical result escalation " + e.id() + " for lab order " + id);
            idempotency.remember(ctx.tenantId(), idempotencyKey, hash, e.id());
            return e;
        });
    }

    public List<Escalation> escalations(TenantContext ctx, String id) {
        var a = readerAccess(ctx);
        return tx.execute(ctx, () -> { LabOrder o = load(ctx, id, false); labs.clinicalAccess().check(ctx, a, o.patientId(), o.facilityId(), "lab_critical_escalations", o.id()); return w3.escalations(ctx.tenantId(), id); });
    }

    public WorkflowState state(TenantContext ctx, String id) {
        var a = readerAccess(ctx);
        return tx.execute(ctx, () -> {
            LabOrder o = load(ctx, id, false);
            labs.clinicalAccess().check(ctx, a, o.patientId(), o.facilityId(), "lab_workflow", o.id());
            var versions = w3.versions(ctx.tenantId(), id);
            boolean critical = versions.isEmpty() ? o.hasCritical() : versions.get(versions.size() - 1).hasCritical();
            boolean ack = w3.escalations(ctx.tenantId(), id).stream().anyMatch(Escalation::readBackConfirmed);
            String rs = o.awaitingRelease() ? "awaiting_release" : versions.isEmpty() ? (o.status() == LabOrder.Status.COMPLETED ? "legacy_completed" : "no_results") : "released";
            return new WorkflowState(rs, versions.size(), critical, ack, repo.isLegacyAccession(ctx.tenantId(), id));
        });
    }

    private LabOrder load(TenantContext ctx, String id, boolean forUpdate) {
        LabOrder o = repo.findLab(ctx.tenantId(), id, forUpdate).orElseThrow(() -> new DiagnosticsException(Kind.NOT_FOUND, "lab order not found"));
        if (!ctx.canAccessFacility(o.facilityId())) throw new DiagnosticsException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        return o;
    }

    private static LabOrder transition(java.util.function.Supplier<LabOrder> s) {
        try { return s.get(); } catch (DiagnosticsValidationException e) { throw new DiagnosticsException(Kind.INVALID, e.getMessage()); }
    }
    private static void requireKey(String k) { if (k == null || k.isBlank()) throw new DiagnosticsException(Kind.INVALID, "Idempotency-Key header is required"); }
    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }
    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new DiagnosticsException(Kind.FORBIDDEN, "role not permitted");
    }
}
