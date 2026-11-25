package com.opeshealth.governance.application.quality;

import com.opeshealth.governance.domain.quality.Quality.*;
import com.opeshealth.governance.application.GovernanceEvents;
import com.opeshealth.governance.application.PatientDirectory;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Module 76 Incident, Risk and Quality (D1421-D1429). Role is checked before the body; the tenant by RLS; the facility on every call and on every idempotent replay; writes are idempotent
 * (Idempotency-Key) or guarded by If-Match; every write is audited with ids and states only (never the narrative or a patient name).
 *
 * <p>Anonymous reports: the reporter id is never stored, the creation is not written to the actor-bearing audit trail and no outbox event names the reporter. Severity levels (code, labels, rank,
 * whether an RCA is required) are clinic configuration: versioned (insert-only history), audited, admin only, and EMPTY until the clinic configures them; triage with no configured level is refused.
 */
public class QualityService {
    /** Placeholder roles (docs/CLINICAL_REVIEW_TODO.md): any staff desk may report; only the clinic admin triages, investigates, assigns actions and configures the scale. */
    public static final Set<String> REPORT_ROLES = Set.of("admin", "clinician", "triage_nurse", "ward_nurse", "pharmacist", "lab_technician", "radiographer", "cashier");
    public static final Set<String> MANAGE_ROLES = Set.of("admin");

    public record ReportInput(String facilityId, Type type, boolean anonymous, String patientId, Instant occurredAt, String location, String description) {}
    public record LevelInput(String labelEn, String labelFr, Integer rank, Boolean requiresRca, Boolean active) {}
    public record RcaInput(String method, String findings, String rootCauses) {}
    public record CapaInput(CapaKind kind, String description, String ownerId, LocalDate dueDate) {}
    public record CapaUpdate(CapaStatus status, String completionNote) {}

    private final TenantScopedTransactions tx;
    private final QualityRepository repo;
    private final PatientDirectory patients;
    private final GovernanceEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private AuditRecorder audit = AuditRecorder.NONE;

    public QualityService(TenantScopedTransactions tx, QualityRepository repo, PatientDirectory patients, GovernanceEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.patients = patients; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    public QualityService withAudit(AuditRecorder audit) { this.audit = java.util.Objects.requireNonNull(audit, "audit"); return this; }

    public void authorizeReport(TenantContext ctx) { requireRole(ctx, REPORT_ROLES); }
    public void authorizeManage(TenantContext ctx) { requireRole(ctx, MANAGE_ROLES); }

    // ---- configuration: the severity scale -----------------------------------------------------------------------------------------
    public List<SeverityLevel> levels(TenantContext ctx) {
        requireRole(ctx, MANAGE_ROLES);
        return tx.execute(ctx, () -> repo.severityLevels(ctx.tenantId()));
    }

    /** Creates the level (ifMatch null) or replaces it (ifMatch = current version). The earlier version is kept in the history. */
    public SeverityLevel putLevel(TenantContext ctx, String code, Long ifMatch, LevelInput in) {
        requireRole(ctx, MANAGE_ROLES);
        if (code == null || !code.matches("^[a-z][a-z0-9_]{0,39}$")) throw invalid("code must be lower-case letters, digits and underscore (max 40)");
        if (in == null) throw invalid("body is required");
        String en = text(in.labelEn(), 120, "labelEn"), fr = text(in.labelFr(), 120, "labelFr");
        if (in.rank() == null || in.rank() < 0) throw invalid("rank must be 0 or more");
        return tx.execute(ctx, () -> {
            Instant now = now();
            var cur = repo.severityLevel(ctx.tenantId(), code, true);
            boolean requiresRca = Boolean.TRUE.equals(in.requiresRca()), active = in.active() == null || in.active();
            SeverityLevel next;
            if (cur.isEmpty()) {
                if (ifMatch != null) throw new Failure(Kind.VERSION_CONFLICT, "level does not exist; omit If-Match to create it");
                next = new SeverityLevel(code, en, fr, in.rank(), requiresRca, active, ctx.actorId(), now, 1);
                repo.insertSeverityLevel(ctx.tenantId(), next);
            } else {
                if (ifMatch == null) throw new Failure(Kind.VERSION_CONFLICT, "If-Match is required to change an existing level");
                if (cur.get().version() != ifMatch) throw new Failure(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + cur.get().version());
                next = new SeverityLevel(code, en, fr, in.rank(), requiresRca, active, ctx.actorId(), now, cur.get().version() + 1);
                if (!repo.updateSeverityLevel(ctx.tenantId(), next, ifMatch)) throw new Failure(Kind.VERSION_CONFLICT, "level changed concurrently");
            }
            repo.insertSeverityHistory(ctx.tenantId(), next);
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", "quality-severity:" + code, "Quality severity level " + code + " version " + next.version() + (active ? "" : " (inactive)"));
            return next;
        });
    }

    // ---- reporting ----------------------------------------------------------------------------------------------------------------
    public Incident report(TenantContext ctx, ReportInput in, String idempotencyKey) {
        requireRole(ctx, REPORT_ROLES);
        if (idempotencyKey == null || idempotencyKey.isBlank()) throw invalid("Idempotency-Key header is required");
        if (in == null) throw invalid("body is required");
        if (in.type() == null) throw invalid("type is required");
        String facility = text(in.facilityId(), 64, "facilityId");
        String description = text(in.description(), 4000, "description");
        if (in.occurredAt() == null) throw invalid("occurredAt is required");
        String location = in.location() == null || in.location().isBlank() ? null : text(in.location(), 200, "location");
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("qincident|" + in);
            var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                Incident replayed = repo.findIncident(ctx.tenantId(), prior.get().resultId(), false).orElseThrow(() -> new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key used by another resource"));
                requireFacility(ctx, replayed.facilityId());                                       // facility re-check on replay
                return replayed;
            }
            requireFacility(ctx, facility);
            String patientId = in.patientId() == null || in.patientId().isBlank() ? null : in.patientId();
            if (patientId != null) {
                var pt = patients.find(patientLookup(ctx), patientId).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "patient not found"));
                if (!pt.facilityId().equals(facility)) throw invalid("the patient belongs to another facility");
            }
            Instant now = now();
            if (in.occurredAt().isAfter(now.plus(1, ChronoUnit.MINUTES))) throw invalid("occurredAt cannot be in the future");
            Incident i = new Incident(UUID.randomUUID().toString(), facility, in.type(), in.anonymous(), in.anonymous() ? null : ctx.actorId(), patientId, in.occurredAt(), location, description,
                    Status.REPORTED, null, null, null, null, null, null, null, null, null, null, now, now, 1);
            repo.insertIncident(ctx.tenantId(), i);
            if (!i.anonymous()) audit.record(ctx, facility, "GENERATE_DOCUMENT", i.id(), "Quality incident " + i.id() + " reported (" + i.type().db() + ")");
            publish(ctx, i, "reported");
            idempotency.remember(ctx.tenantId(), idempotencyKey, hash, i.id());
            return i;
        });
    }

    public Incident get(TenantContext ctx, String id) {
        requireRole(ctx, MANAGE_ROLES);
        return tx.execute(ctx, () -> load(ctx, id, false));
    }

    public QualityRepository.Page list(TenantContext ctx, Status status, Type type, String cursor, int limit) {
        requireRole(ctx, MANAGE_ROLES);
        return tx.execute(ctx, () -> repo.pageIncidents(ctx.tenantId(), status, type, ctx.allowedFacilityIds(), cursor, Math.max(1, Math.min(limit, 200))));
    }

    // ---- workflow -----------------------------------------------------------------------------------------------------------------
    /** reported or triaged -> triaged with a configured, active severity level (the level's version is recorded). */
    public Incident triage(TenantContext ctx, String id, long ifMatch, String severityCode) {
        requireRole(ctx, MANAGE_ROLES);
        return tx.execute(ctx, () -> {
            Incident cur = load(ctx, id, true);
            check(cur, ifMatch);
            if (cur.status() != Status.REPORTED && cur.status() != Status.TRIAGED) throw new Failure(Kind.STATE_CONFLICT, "an incident that is " + cur.status().db() + " cannot be triaged");
            String code = text(severityCode, 40, "severityCode");
            SeverityLevel level = repo.severityLevel(ctx.tenantId(), code, false).filter(SeverityLevel::active).orElseThrow(() -> invalid("severity level is not configured or not active"));
            Instant now = now();
            Incident next = cur.with(Status.TRIAGED, level.code(), level.version(), ctx.actorId(), now, null, null, null, now);
            save(ctx, next, ifMatch);
            audit.record(ctx, cur.facilityId(), "GENERATE_DOCUMENT", id, "Quality incident " + id + " triaged " + level.code() + " (scale version " + level.version() + ")");
            publish(ctx, next, "triaged");
            return load(ctx, id, false);
        });
    }

    public Incident startInvestigation(TenantContext ctx, String id, long ifMatch) {
        requireRole(ctx, MANAGE_ROLES);
        return tx.execute(ctx, () -> {
            Incident cur = load(ctx, id, true);
            check(cur, ifMatch);
            if (cur.status() != Status.TRIAGED) throw new Failure(Kind.STATE_CONFLICT, "only a triaged incident can move to investigation (it is " + cur.status().db() + ")");
            save(ctx, cur.with(Status.INVESTIGATING, cur.severityCode(), cur.severityVersion(), cur.triagedBy(), cur.triagedAt(), null, null, null, now()), ifMatch);
            audit.record(ctx, cur.facilityId(), "GENERATE_DOCUMENT", id, "Quality incident " + id + " moved to investigation");
            publish(ctx, cur, "investigation_started");
            return load(ctx, id, false);
        });
    }

    /** Creates or replaces the RCA while the incident is being investigated or acted on. */
    public Rca saveRca(TenantContext ctx, String id, RcaInput in) {
        requireRole(ctx, MANAGE_ROLES);
        if (in == null) throw invalid("body is required");
        String findings = text(in.findings(), 4000, "findings"), causes = text(in.rootCauses(), 4000, "rootCauses");
        String method = in.method() == null || in.method().isBlank() ? null : text(in.method(), 200, "method");
        return tx.execute(ctx, () -> {
            Incident cur = load(ctx, id, true);
            if (cur.status() != Status.INVESTIGATING && cur.status() != Status.ACTIONS) throw new Failure(Kind.STATE_CONFLICT, "an RCA is recorded while the incident is investigating or in actions (it is " + cur.status().db() + ")");
            Instant now = now();
            var existing = repo.findRca(ctx.tenantId(), id);
            Rca r = new Rca(id, method, findings, causes, ctx.actorId(), existing.map(Rca::completedAt).orElse(now), now);
            repo.upsertRca(ctx.tenantId(), r);
            audit.record(ctx, cur.facilityId(), "GENERATE_DOCUMENT", id, "Quality incident " + id + " RCA " + (existing.isPresent() ? "updated" : "recorded"));
            publish(ctx, cur, "rca_saved");
            return r;
        });
    }

    public Rca rca(TenantContext ctx, String id) {
        requireRole(ctx, MANAGE_ROLES);
        return tx.execute(ctx, () -> { load(ctx, id, false); return repo.findRca(ctx.tenantId(), id).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "no RCA recorded")); });
    }

    /** Adds an action while the incident is investigating or in actions; the first action moves it to actions. */
    public Capa addCapa(TenantContext ctx, String id, CapaInput in, String idempotencyKey) {
        requireRole(ctx, MANAGE_ROLES);
        if (idempotencyKey == null || idempotencyKey.isBlank()) throw invalid("Idempotency-Key header is required");
        if (in == null) throw invalid("body is required");
        if (in.kind() == null) throw invalid("kind is required");
        String description = text(in.description(), 2000, "description"), owner = text(in.ownerId(), 120, "ownerId");
        if (in.dueDate() == null) throw invalid("dueDate is required (no default deadline exists)");
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("qcapa|" + id + "|" + in);
            var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                Capa replayed = repo.findCapa(ctx.tenantId(), prior.get().resultId(), false).orElseThrow(() -> new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key used by another resource"));
                requireFacility(ctx, load(ctx, replayed.incidentId(), false).facilityId());
                return replayed;
            }
            Incident cur = load(ctx, id, true);
            if (cur.status() != Status.INVESTIGATING && cur.status() != Status.ACTIONS) throw new Failure(Kind.STATE_CONFLICT, "actions are added while the incident is investigating or in actions (it is " + cur.status().db() + ")");
            Instant now = now();
            Capa c = new Capa(UUID.randomUUID().toString(), id, in.kind(), description, owner, in.dueDate(), CapaStatus.OPEN, null, null, ctx.actorId(), now, now, 1);
            repo.insertCapa(ctx.tenantId(), c);
            if (cur.status() == Status.INVESTIGATING) save(ctx, cur.with(Status.ACTIONS, cur.severityCode(), cur.severityVersion(), cur.triagedBy(), cur.triagedAt(), null, null, null, now), cur.version());
            audit.record(ctx, cur.facilityId(), "GENERATE_DOCUMENT", c.id(), "Quality action " + c.id() + " (" + c.kind().db() + ") added to incident " + id);
            publish(ctx, cur, "action_added");
            idempotency.remember(ctx.tenantId(), idempotencyKey, hash, c.id());
            return c;
        });
    }

    public List<Capa> capas(TenantContext ctx, String id) {
        requireRole(ctx, MANAGE_ROLES);
        return tx.execute(ctx, () -> { load(ctx, id, false); return repo.capas(ctx.tenantId(), id); });
    }

    public Capa updateCapa(TenantContext ctx, String capaId, long ifMatch, CapaUpdate in) {
        requireRole(ctx, MANAGE_ROLES);
        if (in == null || in.status() == null) throw invalid("status is required");
        return tx.execute(ctx, () -> {
            Capa cur = repo.findCapa(ctx.tenantId(), capaId, true).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "action not found"));
            Incident inc = load(ctx, cur.incidentId(), false);
            if (cur.version() != ifMatch) throw new Failure(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + cur.version());
            if (!cur.status().canMoveTo(in.status())) throw new Failure(Kind.STATE_CONFLICT, "an action that is " + cur.status().db() + " cannot move to " + in.status().db());
            if (inc.status() == Status.CLOSED) throw new Failure(Kind.STATE_CONFLICT, "the incident is closed");
            String note = in.completionNote() == null || in.completionNote().isBlank() ? null : text(in.completionNote(), 2000, "completionNote");
            if (in.status() == CapaStatus.DONE && note == null) throw invalid("completionNote is required to complete an action");
            Instant now = now();
            Capa next = new Capa(cur.id(), cur.incidentId(), cur.kind(), cur.description(), cur.ownerId(), cur.dueDate(), in.status(), note, in.status().finished() ? now : null, cur.createdBy(), cur.createdAt(), now, cur.version() + 1);
            if (!repo.updateCapa(ctx.tenantId(), next, ifMatch)) throw new Failure(Kind.VERSION_CONFLICT, "action changed concurrently");
            audit.record(ctx, inc.facilityId(), "GENERATE_DOCUMENT", cur.id(), "Quality action " + cur.id() + " " + in.status().db());
            publish(ctx, inc, "action_" + in.status().db());
            return next;
        });
    }

    /** actions or investigating -> closed. Needs the RCA when the triage level requires it (configuration), and every action finished. */
    public Incident close(TenantContext ctx, String id, long ifMatch, String closureSummary) {
        requireRole(ctx, MANAGE_ROLES);
        String summary = text(closureSummary, 2000, "closureSummary");
        return tx.execute(ctx, () -> {
            Incident cur = load(ctx, id, true);
            check(cur, ifMatch);
            if (cur.status() != Status.INVESTIGATING && cur.status() != Status.ACTIONS) throw new Failure(Kind.STATE_CONFLICT, "only an incident under investigation or in actions can be closed (it is " + cur.status().db() + ")");
            var level = repo.severityLevel(ctx.tenantId(), cur.severityCode(), false);
            if (level.map(SeverityLevel::requiresRca).orElse(false) && repo.findRca(ctx.tenantId(), id).isEmpty()) throw new Failure(Kind.STATE_CONFLICT, "the severity level requires an RCA before closing");
            int open = repo.unfinishedCapas(ctx.tenantId(), id);
            if (open > 0) throw new Failure(Kind.STATE_CONFLICT, open + " action(s) are not finished");
            Instant now = now();
            save(ctx, cur.with(Status.CLOSED, cur.severityCode(), cur.severityVersion(), cur.triagedBy(), cur.triagedAt(), ctx.actorId(), now, summary, now), ifMatch);
            audit.record(ctx, cur.facilityId(), "GENERATE_DOCUMENT", id, "Quality incident " + id + " closed");
            publish(ctx, cur, "closed");
            return load(ctx, id, false);
        });
    }

    /** Lessons shared: only after closure, once. */
    public Incident shareLessons(TenantContext ctx, String id, long ifMatch, String lessons) {
        requireRole(ctx, MANAGE_ROLES);
        String text = text(lessons, 4000, "lessons");
        return tx.execute(ctx, () -> {
            Incident cur = load(ctx, id, true);
            check(cur, ifMatch);
            if (cur.status() != Status.CLOSED) throw new Failure(Kind.STATE_CONFLICT, "lessons are shared after the incident is closed");
            if (cur.lessonsSharedAt() != null) throw new Failure(Kind.STATE_CONFLICT, "lessons were already shared");
            save(ctx, cur.withLessons(text, ctx.actorId(), now()), ifMatch);
            audit.record(ctx, cur.facilityId(), "GENERATE_DOCUMENT", id, "Quality incident " + id + " lessons shared");
            publish(ctx, cur, "lessons_shared");
            return load(ctx, id, false);
        });
    }

    // ---- helpers ------------------------------------------------------------------------------------------------------------------
    private Incident load(TenantContext ctx, String id, boolean forUpdate) {
        Incident i = repo.findIncident(ctx.tenantId(), id, forUpdate).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "incident not found"));
        requireFacility(ctx, i.facilityId());
        return i;
    }

    private static void check(Incident cur, long ifMatch) {
        if (cur.version() != ifMatch) throw new Failure(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + cur.version());
    }

    private void save(TenantContext ctx, Incident next, long ifMatch) {
        if (!repo.updateIncident(ctx.tenantId(), next, ifMatch)) throw new Failure(Kind.VERSION_CONFLICT, "incident changed concurrently");
    }

    /** Ids, type, status and severity code only: no narrative, no reporter, no patient leaves the module. */
    private void publish(TenantContext ctx, Incident i, String what) {
        events.publish(ctx, i.facilityId(), i.id(), "quality_incident", "governance.quality_incident." + what,
                "{\"incidentId\":\"" + i.id() + "\",\"type\":\"" + i.type().db() + "\",\"event\":\"" + what + "\"}");
    }

    /** Reporting is open to every staff desk (REPORT_ROLES, already enforced); the patient link only needs existence and the facility match, which the narrow summary gives to the internal system role. Same tenant, same facilities, same actor: no tenant or facility widening. */
    private static TenantContext patientLookup(TenantContext ctx) {
        return new TenantContext(ctx.tenantId(), ctx.allowedFacilityIds(), ctx.actorId(), Set.of("system"), ctx.mfaVerified());
    }

    private static void requireFacility(TenantContext ctx, String facilityId) {
        if (!ctx.canAccessFacility(facilityId)) throw new Failure(Kind.FACILITY_FORBIDDEN, "facility not allowed");
    }

    private static String text(String v, int max, String what) {
        if (v == null || v.isBlank()) throw invalid(what + " is required");
        if (v.length() > max) throw invalid(what + " too long (max " + max + ")");
        return v;
    }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }
    private static Failure invalid(String m) { return new Failure(Kind.INVALID, m); }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new Failure(Kind.FORBIDDEN, "role not permitted");
    }
}
