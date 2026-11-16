package com.opeshealth.governance.application.schoolhealth;

import com.opeshealth.governance.application.GovernanceEvents;
import com.opeshealth.governance.application.PatientDirectory;
import com.opeshealth.governance.domain.schoolhealth.SchoolHealth;
import com.opeshealth.governance.domain.schoolhealth.SchoolHealth.*;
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
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Module 97 School Health Screening and Parent Notification (verification required, from memory: WHO and UNESCO Global standards for health-promoting schools (2021); rules 'pending' in docs/CERTIFICATION_REGISTER.md). Role before body; facility checked on every call and on every idempotent replay;
 * create is idempotent (Idempotency-Key); every transition is If-Match guarded and role checked per transition; audit and outbox carry ids and states only (never the typed content).
 * No screening threshold or referral criterion is built in: findings and the referral decision are typed by the school nurse or clinician.
 */
public class SchoolHealthService {
    /** Placeholder roles (docs/CLINICAL_REVIEW_TODO.md). */
    public static final Set<String> CREATE_ROLES = Set.of("admin", "clinician", "triage_nurse");
    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "triage_nurse");

    private final TenantScopedTransactions tx;
    private final SchoolHealthRepository repo;
    private final PatientDirectory patients;
    private final GovernanceEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private AuditRecorder audit = AuditRecorder.NONE;

    public SchoolHealthService(TenantScopedTransactions tx, SchoolHealthRepository repo, PatientDirectory patients, GovernanceEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.patients = patients; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    public SchoolHealthService withAudit(AuditRecorder audit) { this.audit = java.util.Objects.requireNonNull(audit, "audit"); return this; }

    public void authorizeCreate(TenantContext ctx) { requireRole(ctx, CREATE_ROLES); }
    public void authorizeRead(TenantContext ctx) { requireRole(ctx, READ_ROLES); }
    public void authorizeTransition(TenantContext ctx, String name) { requireRole(ctx, find(name).roles()); }

    public Rec create(TenantContext ctx, String facilityId, String patientId, Map<String, Object> in, String key) {
        requireRole(ctx, CREATE_ROLES);
        if (key == null || key.isBlank()) throw invalid("Idempotency-Key header is required");
        if (in == null) throw invalid("body is required");
        String facility = text(facilityId, 64, "facilityId");
        String patient = text(patientId, 120, "patientId");
        Map<String, String> values = validate(SchoolHealth.CREATE_FIELDS, in);
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("school_screening|" + facility + "|" + patient + "|" + values);
            var prior = idempotency.find(ctx.tenantId(), key);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                return load(ctx, prior.get().resultId(), false, "Idempotency-Key used by another resource");
            }
            requireFacility(ctx, facility);
            var pt = patients.find(systemLookup(ctx), patient).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "patient not found"));
            if (!pt.facilityId().equals(facility)) throw invalid("the patient belongs to another facility");
            Instant now = now();
            Rec r = new Rec(UUID.randomUUID().toString(), facility, patient, values, Status.SCREENED, ctx.actorId(), now, now, 1);
            repo.insert(ctx.tenantId(), r);
            audit.record(ctx, facility, "GENERATE_DOCUMENT", r.id(), "School Health Screening and Parent Notification record " + r.id() + " created");
            publish(ctx, r, "created");
            idempotency.remember(ctx.tenantId(), key, hash, r.id());
            return r;
        });
    }

    public Rec get(TenantContext ctx, String id) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> load(ctx, id, false, null));
    }

    public SchoolHealthRepository.Page list(TenantContext ctx, Status status, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.page(ctx.tenantId(), status, ctx.allowedFacilityIds(), cursor, Math.max(1, Math.min(limit, 200))));
    }

    /** Records whose date field {@code dateKey} is on or before {@code asOf} (default today, UTC) while in the listed states. */
    public List<Rec> due(TenantContext ctx, String dateKey, List<Status> statuses, LocalDate asOf) {
        requireRole(ctx, READ_ROLES);
        LocalDate d = asOf == null ? LocalDate.now(clock.withZone(ZoneOffset.UTC)) : asOf;
        return tx.execute(ctx, () -> repo.dueOn(ctx.tenantId(), dateKey, statuses, d, ctx.allowedFacilityIds(), 200));
    }

    /** assessment: screened -> assessed. */
    public Rec assessment(TenantContext ctx, String id, long ifMatch, Map<String, Object> in) { return transition(ctx, "assessment", id, ifMatch, in); }

    /** parentNotification: assessed -> notified. */
    public Rec parentNotification(TenantContext ctx, String id, long ifMatch, Map<String, Object> in) { return transition(ctx, "parentNotification", id, ifMatch, in); }

    /** referral: notified -> referred. */
    public Rec referral(TenantContext ctx, String id, long ifMatch, Map<String, Object> in) { return transition(ctx, "referral", id, ifMatch, in); }

    /** closure: assessed/notified/referred -> closed. */
    public Rec closure(TenantContext ctx, String id, long ifMatch, Map<String, Object> in) { return transition(ctx, "closure", id, ifMatch, in); }

    private Rec transition(TenantContext ctx, String name, String id, long ifMatch, Map<String, Object> in) {
        Transition t = find(name);
        requireRole(ctx, t.roles());
        if (in == null && t.fields().stream().anyMatch(F::required)) throw invalid("body is required");
        Map<String, String> values = validate(t.fields(), in == null ? Map.of() : in);
        return tx.execute(ctx, () -> {
            Rec cur = load(ctx, id, true, null);
            if (cur.version() != ifMatch) throw new Failure(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + cur.version());
            if (!t.from().contains(cur.status())) throw new Failure(Kind.STATE_CONFLICT, "a record that is " + cur.status().db() + " cannot take '" + name + "'");
            Instant now = now();
            Map<String, String> more = new LinkedHashMap<>(values);
            more.put(name + "By", ctx.actorId());
            more.put(name + "At", now.toString());
            Rec next = cur.with(more, t.to(), now);
            if (!repo.update(ctx.tenantId(), next, ifMatch)) throw new Failure(Kind.VERSION_CONFLICT, "record changed concurrently");
            audit.record(ctx, cur.facilityId(), "GENERATE_DOCUMENT", id, "School Health Screening and Parent Notification record " + id + " " + name + " -> " + t.to().db());
            publish(ctx, next, name);
            return load(ctx, id, false, null);
        });
    }

    // ---- helpers ------------------------------------------------------------------------------------------------------------------
    private static Transition find(String name) {
        return SchoolHealth.TRANSITIONS.stream().filter(t -> t.name().equals(name)).findFirst().orElseThrow(() -> new Failure(Kind.NOT_FOUND, "unknown action"));
    }

    private Rec load(TenantContext ctx, String id, boolean forUpdate, String missingAs) {
        Rec r = repo.find(ctx.tenantId(), id, forUpdate).orElseThrow(() -> new Failure(missingAs == null ? Kind.NOT_FOUND : Kind.IDEMPOTENCY_CONFLICT, missingAs == null ? "record not found" : missingAs));
        requireFacility(ctx, r.facilityId());
        return r;
    }

    /** Typed validation of the supplied values against the field definitions; absent optional values are simply not stored. */
    static Map<String, String> validate(List<F> defs, Map<String, Object> in) {
        Map<String, String> out = new LinkedHashMap<>();
        for (F f : defs) {
            Object raw = in.get(f.name());
            String v = raw == null ? null : raw.toString();
            if (v == null || v.isBlank()) { if (f.required()) throw invalid(f.name() + " is required"); continue; }
            switch (f.type()) {
                case "text" -> { if (v.length() > f.max()) throw invalid(f.name() + " too long (max " + f.max() + ")"); }
                case "enum" -> { if (!f.values().contains(v)) throw invalid(f.name() + " must be one of " + f.values()); }
                case "date" -> { try { v = LocalDate.parse(v).toString(); } catch (DateTimeParseException e) { throw invalid(f.name() + " must be an ISO date"); } }
                case "bool" -> { if (!v.equals("true") && !v.equals("false")) throw invalid(f.name() + " must be true or false"); }
                case "int" -> { try { v = Integer.toString(Integer.parseInt(v)); } catch (NumberFormatException e) { throw invalid(f.name() + " must be an integer"); } }
                default -> throw new IllegalStateException(f.type());
            }
            out.put(f.name(), v);
        }
        return out;
    }

    /** Ids and the event name only: no typed content leaves the module. */
    private void publish(TenantContext ctx, Rec r, String what) {
        events.publish(ctx, r.facilityId(), r.id(), "school_screening", "governance.school_screening." + what, "{\"id\":\"" + r.id() + "\",\"event\":\"" + what + "\"}");
    }

    /** Existence and facility match of the patient only (same tenant, facilities and actor; internal system role, the narrow summary is closed to some staff desks). */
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
