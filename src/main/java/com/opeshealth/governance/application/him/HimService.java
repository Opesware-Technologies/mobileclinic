package com.opeshealth.governance.application.him;

import com.opeshealth.governance.application.GovernanceEvents;
import com.opeshealth.governance.application.PatientDirectory;
import com.opeshealth.governance.domain.him.Him.*;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Module 79 chart tracking and retention (verification required, from memory: ISO 15489-1:2016; rules 'pending' in docs/CERTIFICATION_REGISTER.md). Role before body; facility on every call and replay;
 * register is idempotent; every change is If-Match guarded; audit records ids and states only. Retention rules are versioned clinic configuration that ships empty: registering a chart whose class has no
 * active rule is refused, so no period is ever assumed.
 */
public class HimService {
    /** Placeholder roles (docs/CLINICAL_REVIEW_TODO.md): admin configures and destroys; admin, clinician and triage_nurse register and move charts. */
    public static final Set<String> MANAGE_ROLES = Set.of("admin");
    public static final Set<String> TRACK_ROLES = Set.of("admin", "clinician", "triage_nurse", "ward_nurse");

    public record RuleInput(String labelEn, String labelFr, Integer retentionYears, String authorityRef, Boolean active) {}
    public record RegisterInput(String facilityId, String patientId, String recordClass, LocalDate closedOn, String location) {}
    public record DestroyInput(String authorisedBy, String certificateRef) {}

    private final TenantScopedTransactions tx;
    private final HimRepository repo;
    private final PatientDirectory patients;
    private final GovernanceEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private AuditRecorder audit = AuditRecorder.NONE;

    public HimService(TenantScopedTransactions tx, HimRepository repo, PatientDirectory patients, GovernanceEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.patients = patients; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    public HimService withAudit(AuditRecorder audit) { this.audit = java.util.Objects.requireNonNull(audit, "audit"); return this; }

    public void authorizeTrack(TenantContext ctx) { requireRole(ctx, TRACK_ROLES); }
    public void authorizeManage(TenantContext ctx) { requireRole(ctx, MANAGE_ROLES); }

    // ---- configuration: retention rules -------------------------------------------------------------------------------------------
    public List<Rule> rules(TenantContext ctx) {
        requireRole(ctx, TRACK_ROLES);
        return tx.execute(ctx, () -> repo.rules(ctx.tenantId()));
    }

    /** Creates the rule (ifMatch null) or replaces it (ifMatch = current version); the earlier version stays in the history. */
    public Rule putRule(TenantContext ctx, String recordClass, Long ifMatch, RuleInput in) {
        requireRole(ctx, MANAGE_ROLES);
        if (recordClass == null || !recordClass.matches("^[a-z][a-z0-9_]{0,39}$")) throw invalid("recordClass must be lower-case letters, digits and underscore (max 40)");
        if (in == null) throw invalid("body is required");
        String en = text(in.labelEn(), 120, "labelEn"), fr = text(in.labelFr(), 120, "labelFr"), ref = text(in.authorityRef(), 300, "authorityRef");
        if (in.retentionYears() == null || in.retentionYears() < 1 || in.retentionYears() > 200) throw invalid("retentionYears must be between 1 and 200 (no default exists)");
        return tx.execute(ctx, () -> {
            Instant now = now();
            var cur = repo.rule(ctx.tenantId(), recordClass, true);
            boolean active = in.active() == null || in.active();
            Rule next;
            if (cur.isEmpty()) {
                if (ifMatch != null) throw new Failure(Kind.VERSION_CONFLICT, "rule does not exist; omit If-Match to create it");
                next = new Rule(recordClass, en, fr, in.retentionYears(), ref, active, ctx.actorId(), now, 1);
                repo.insertRule(ctx.tenantId(), next);
            } else {
                if (ifMatch == null) throw new Failure(Kind.VERSION_CONFLICT, "If-Match is required to change an existing rule");
                if (cur.get().version() != ifMatch) throw new Failure(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + cur.get().version());
                next = new Rule(recordClass, en, fr, in.retentionYears(), ref, active, ctx.actorId(), now, cur.get().version() + 1);
                if (!repo.updateRule(ctx.tenantId(), next, ifMatch)) throw new Failure(Kind.VERSION_CONFLICT, "rule changed concurrently");
            }
            repo.insertRuleHistory(ctx.tenantId(), next);
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", "him-retention:" + recordClass, "Retention rule " + recordClass + " version " + next.version() + (active ? "" : " (inactive)"));
            return next;
        });
    }

    // ---- charts -------------------------------------------------------------------------------------------------------------------
    public Chart register(TenantContext ctx, RegisterInput in, String key) {
        requireRole(ctx, TRACK_ROLES);
        if (key == null || key.isBlank()) throw invalid("Idempotency-Key header is required");
        if (in == null) throw invalid("body is required");
        String facility = text(in.facilityId(), 64, "facilityId"), patient = text(in.patientId(), 120, "patientId"), cls = text(in.recordClass(), 40, "recordClass"), loc = text(in.location(), 200, "location");
        if (in.closedOn() == null) throw invalid("closedOn is required");
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("himchart|" + in);
            var prior = idempotency.find(ctx.tenantId(), key);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                Chart replayed = repo.findChart(ctx.tenantId(), prior.get().resultId(), false).orElseThrow(() -> new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key used by another resource"));
                requireFacility(ctx, replayed.facilityId());
                return replayed;
            }
            requireFacility(ctx, facility);
            Rule rule = repo.rule(ctx.tenantId(), cls, false).filter(Rule::active).orElseThrow(() -> invalid("no active retention rule is configured for this record class"));
            var pt = patients.find(systemLookup(ctx), patient).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "patient not found"));
            if (!pt.facilityId().equals(facility)) throw invalid("the patient belongs to another facility");
            Instant now = now();
            Chart c = new Chart(UUID.randomUUID().toString(), facility, patient, cls, in.closedOn(), in.closedOn().plusYears(rule.retentionYears()), rule.version(), loc, Status.FILED, null, null, null, null,
                    ctx.actorId(), now, now, 1);
            repo.insertChart(ctx.tenantId(), c);
            audit.record(ctx, facility, "GENERATE_DOCUMENT", c.id(), "Chart " + c.id() + " registered (" + cls + ", rule version " + rule.version() + ")");
            publish(ctx, c, "registered");
            idempotency.remember(ctx.tenantId(), key, hash, c.id());
            return c;
        });
    }

    public Chart get(TenantContext ctx, String id) {
        requireRole(ctx, TRACK_ROLES);
        return tx.execute(ctx, () -> load(ctx, id, false));
    }

    public HimRepository.Page list(TenantContext ctx, Status status, String cursor, int limit) {
        requireRole(ctx, TRACK_ROLES);
        return tx.execute(ctx, () -> repo.pageCharts(ctx.tenantId(), status, ctx.allowedFacilityIds(), cursor, Math.max(1, Math.min(limit, 200))));
    }

    public List<Movement> movements(TenantContext ctx, String id) {
        requireRole(ctx, TRACK_ROLES);
        return tx.execute(ctx, () -> { load(ctx, id, false); return repo.movements(ctx.tenantId(), id); });
    }

    /** filed -> checked_out; the borrower and the reason are recorded. */
    public Chart checkOut(TenantContext ctx, String id, long ifMatch, String borrower, String reason) {
        requireRole(ctx, TRACK_ROLES);
        String who = text(borrower, 200, "borrower");
        String why = reason == null || reason.isBlank() ? null : text(reason, 500, "reason");
        return move(ctx, id, ifMatch, Status.FILED, Status.CHECKED_OUT, "out", who, why, null);
    }

    /** checked_out -> filed, at the stated location. */
    public Chart checkIn(TenantContext ctx, String id, long ifMatch, String location) {
        requireRole(ctx, TRACK_ROLES);
        String loc = text(location, 200, "location");
        return move(ctx, id, ifMatch, Status.CHECKED_OUT, Status.FILED, "in", loc, null, loc);
    }

    private Chart move(TenantContext ctx, String id, long ifMatch, Status from, Status to, String dir, String party, String reason, String newLocation) {
        return tx.execute(ctx, () -> {
            Chart cur = load(ctx, id, true);
            check(cur, ifMatch);
            if (cur.status() != from) throw new Failure(Kind.STATE_CONFLICT, "chart is " + cur.status().db() + ", expected " + from.db());
            Instant now = now();
            save(ctx, new Chart(id, cur.facilityId(), cur.patientId(), cur.recordClass(), cur.closedOn(), cur.retentionDue(), cur.ruleVersion(), newLocation == null ? cur.location() : newLocation, to, null, null, null, null,
                    cur.createdBy(), cur.createdAt(), now, cur.version()), ifMatch);
            repo.insertMovement(ctx.tenantId(), new Movement(UUID.randomUUID().toString(), id, dir, party, reason, ctx.actorId(), now));
            audit.record(ctx, cur.facilityId(), "GENERATE_DOCUMENT", id, "Chart " + id + " checked " + dir);
            publish(ctx, cur, "checked_" + dir);
            return load(ctx, id, false);
        });
    }

    /** Filed charts whose retention due date is on or before {@code asOf} (default: today, UTC). */
    public List<Chart> destructionDue(TenantContext ctx, LocalDate asOf) {
        requireRole(ctx, MANAGE_ROLES);
        LocalDate d = asOf == null ? LocalDate.now(clock.withZone(ZoneOffset.UTC)) : asOf;
        return tx.execute(ctx, () -> repo.destructionDue(ctx.tenantId(), d, ctx.allowedFacilityIds(), 200));
    }

    /** filed -> destroyed, only on or after the retention due date, with the authorising person and the certificate reference. */
    public Chart destroy(TenantContext ctx, String id, long ifMatch, DestroyInput in) {
        requireRole(ctx, MANAGE_ROLES);
        if (in == null) throw invalid("body is required");
        String auth = text(in.authorisedBy(), 120, "authorisedBy"), cert = text(in.certificateRef(), 120, "certificateRef");
        return tx.execute(ctx, () -> {
            Chart cur = load(ctx, id, true);
            check(cur, ifMatch);
            if (cur.status() != Status.FILED) throw new Failure(Kind.STATE_CONFLICT, "only a filed chart can be destroyed (it is " + cur.status().db() + ")");
            Instant now = now();
            if (now.atZone(ZoneOffset.UTC).toLocalDate().isBefore(cur.retentionDue())) throw new Failure(Kind.STATE_CONFLICT, "retention period has not ended (due " + cur.retentionDue() + ")");
            save(ctx, new Chart(id, cur.facilityId(), cur.patientId(), cur.recordClass(), cur.closedOn(), cur.retentionDue(), cur.ruleVersion(), cur.location(), Status.DESTROYED, now, ctx.actorId(), auth, cert,
                    cur.createdBy(), cur.createdAt(), now, cur.version()), ifMatch);
            audit.record(ctx, cur.facilityId(), "GENERATE_DOCUMENT", id, "Chart " + id + " destroyed, certificate " + cert);
            publish(ctx, cur, "destroyed");
            return load(ctx, id, false);
        });
    }

    // ---- helpers ------------------------------------------------------------------------------------------------------------------
    private Chart load(TenantContext ctx, String id, boolean forUpdate) {
        Chart c = repo.findChart(ctx.tenantId(), id, forUpdate).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "chart not found"));
        requireFacility(ctx, c.facilityId());
        return c;
    }

    private static void check(Chart cur, long ifMatch) {
        if (cur.version() != ifMatch) throw new Failure(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + cur.version());
    }

    private void save(TenantContext ctx, Chart next, long ifMatch) {
        if (!repo.updateChart(ctx.tenantId(), next, ifMatch)) throw new Failure(Kind.VERSION_CONFLICT, "chart changed concurrently");
    }

    private void publish(TenantContext ctx, Chart c, String what) {
        events.publish(ctx, c.facilityId(), c.id(), "him_chart", "governance.him_chart." + what, "{\"chartId\":\"" + c.id() + "\",\"event\":\"" + what + "\"}");
    }

    /** Existence and facility match of the patient only (same tenant, facilities and actor; internal system role). */
    private static TenantContext systemLookup(TenantContext ctx) {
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
