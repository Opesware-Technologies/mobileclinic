package com.opeshealth.specialties.application.clinicforms;

import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.specialties.application.PatientDirectory;
import com.opeshealth.specialties.application.SpecialtiesEvents;
import com.opeshealth.specialties.application.SpecialtiesException;
import com.opeshealth.specialties.application.SpecialtiesException.Kind;
import com.opeshealth.specialties.application.SpecialtiesRepository.Page;
import com.opeshealth.specialties.domain.clinicforms.ClinicForm;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Create/read/update of one module's specialty clinic forms (Pass 11a, D536-D540). Role check first, then body validation. Events and audit
 * details carry ids only (no form type, notes or answers: D538). Audit: CREATE_ENCOUNTER on create (the existing programme precedent, D250);
 * no AuditAction in the pinned vocabulary fits an update, so updates are evidenced by the outbox event and version only.
 */
public class ClinicFormService {
    public record Input(String patientId, String facilityId, String formType, String notes, JsonNode answers) {}
    public record Update(String notes, JsonNode answers) {}

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final int MAX_DEPTH = 8;

    private final ClinicFormSpec spec;
    private final TenantScopedTransactions tx;
    private final ClinicFormRepository repo;
    private final PatientDirectory patients;
    private final SpecialtiesEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private AuditRecorder audit = AuditRecorder.NONE;

    public ClinicFormService(ClinicFormSpec spec, TenantScopedTransactions tx, ClinicFormRepository repo, PatientDirectory patients, SpecialtiesEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.spec = spec; this.tx = tx; this.repo = repo; this.patients = patients; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    public ClinicFormService withAudit(AuditRecorder audit) {
        this.audit = java.util.Objects.requireNonNull(audit, "audit");
        return this;
    }

    public ClinicFormSpec spec() { return spec; }

    public ClinicForm create(TenantContext ctx, Input in, String idempotencyKey) {
        requireRole(ctx, spec.writeRoles());
        if (in == null || in.formType() == null || !spec.formTypes().contains(in.formType())) throw new SpecialtiesException(Kind.INVALID, "unknown formType for " + spec.moduleKey());
        String notes = notes(in.notes());
        String answers = answers(in.answers());
        boolean facilityLevel = spec.facilityLevelTypes().contains(in.formType());
        return tx.execute(ctx, () -> {
            String hash = null;
            if (idempotencyKey != null && idempotency != null) {
                hash = IdempotencyKeys.sha256(spec.moduleKey() + "|" + in.patientId() + "|" + in.facilityId() + "|" + in.formType() + "|" + notes + "|" + answers);
                var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw new SpecialtiesException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    ClinicForm replay = repo.find(spec.table(), ctx.tenantId(), prior.get().resultId()).orElseThrow();
                    if (!ctx.canAccessFacility(replay.facilityId())) throw new SpecialtiesException(Kind.FACILITY_FORBIDDEN, "facility not allowed");   // replay re-checks facility access
                    return replay;
                }
            }
            String facilityId;
            String patientId;
            if (facilityLevel) {
                if (in.patientId() != null) throw new SpecialtiesException(Kind.INVALID, "this form is facility-level: patientId must be absent");
                if (in.facilityId() == null || in.facilityId().isBlank()) throw new SpecialtiesException(Kind.INVALID, "facilityId is required for a facility-level form");
                if (!ctx.canAccessFacility(in.facilityId())) throw new SpecialtiesException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
                facilityId = in.facilityId();
                patientId = null;
            } else {
                if (in.patientId() == null || in.patientId().isBlank()) throw new SpecialtiesException(Kind.INVALID, "patientId is required");
                PatientSummary pt = patients.find(ctx, in.patientId()).orElseThrow(() -> new SpecialtiesException(Kind.NOT_FOUND, "patient not found"));
                facilityId = pt.facilityId();
                patientId = pt.id();
            }
            Instant now = now();
            ClinicForm f = new ClinicForm(UUID.randomUUID().toString(), facilityId, patientId, in.formType(), notes, answers, ctx.actorId(), now, ctx.actorId(), now, 1);
            repo.insert(spec.table(), ctx.tenantId(), f);
            events.publish(ctx, facilityId, f.id(), spec.aggregateType(), "specialties." + spec.moduleKey() + ".form_recorded", payload(f));
            audit.record(ctx, facilityId, "CREATE_ENCOUNTER", f.id(), "Recorded " + spec.moduleKey() + " clinic form " + f.id());
            if (hash != null) idempotency.remember(ctx.tenantId(), idempotencyKey, hash, f.id());
            return f;
        });
    }

    public ClinicForm update(TenantContext ctx, String id, long expectedVersion, Update in) {
        requireRole(ctx, spec.writeRoles());
        if (in == null) throw new SpecialtiesException(Kind.INVALID, "body is required");
        String notes = notes(in.notes());
        String answers = answers(in.answers());
        return tx.execute(ctx, () -> {
            ClinicForm cur = visible(ctx, id);
            if (cur.version() != expectedVersion) throw new SpecialtiesException(Kind.PRECONDITION_FAILED, "version mismatch");
            ClinicForm next = new ClinicForm(cur.id(), cur.facilityId(), cur.patientId(), cur.formType(), notes, answers, cur.createdByActor(), cur.createdAt(), ctx.actorId(), now(), cur.version() + 1);
            if (!repo.update(spec.table(), ctx.tenantId(), next, expectedVersion)) throw new SpecialtiesException(Kind.PRECONDITION_FAILED, "version mismatch");
            events.publish(ctx, next.facilityId(), next.id(), spec.aggregateType(), "specialties." + spec.moduleKey() + ".form_updated", payload(next));
            return next;
        });
    }

    public ClinicForm get(TenantContext ctx, String id) {
        requireRole(ctx, spec.readRoles());
        return tx.execute(ctx, () -> visible(ctx, id));
    }

    public Page<ClinicForm> list(TenantContext ctx, String patientId, String formType, String cursor, int limit) {
        requireRole(ctx, spec.readRoles());
        if (formType != null && !spec.formTypes().contains(formType)) throw new SpecialtiesException(Kind.INVALID, "unknown formType for " + spec.moduleKey());
        Set<String> hidden = spec.hiddenTypesFor(ctx.roles());
        if (formType != null && hidden.contains(formType)) throw new SpecialtiesException(Kind.FORBIDDEN, "role not permitted");
        return tx.execute(ctx, () -> {
            try {
                return repo.list(spec.table(), ctx.tenantId(), patientId, formType, hidden, ctx.allowedFacilityIds(), cursor, Math.max(1, Math.min(limit, 200)));
            } catch (IllegalArgumentException e) {
                throw new SpecialtiesException(Kind.INVALID, "invalid cursor");
            }
        });
    }

    /** Blueprint 4.x specialist report "sessions completed": record counts per form type in [from, to). Counts only, no PHI. */
    public Map<String, Long> countsByType(TenantContext ctx, Instant from, Instant to) {
        requireRole(ctx, spec.readRoles());
        if (from == null || to == null || !from.isBefore(to)) throw new SpecialtiesException(Kind.INVALID, "from must be before to");
        return tx.execute(ctx, () -> repo.countByType(spec.table(), ctx.tenantId(), ctx.allowedFacilityIds(), from, to));
    }

    private ClinicForm visible(TenantContext ctx, String id) {
        ClinicForm f = repo.find(spec.table(), ctx.tenantId(), id).orElseThrow(() -> new SpecialtiesException(Kind.NOT_FOUND, "clinic form not found"));
        if (!ctx.canAccessFacility(f.facilityId())) throw new SpecialtiesException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        requireRole(ctx, spec.readRolesFor(f.formType()));
        return f;
    }

    private static String payload(ClinicForm f) {
        return "{\"recordId\":\"" + f.id() + "\",\"version\":" + f.version() + (f.patientId() == null ? "" : ",\"patientId\":\"" + f.patientId() + "\"") + "}";
    }

    private static String notes(String n) {
        if (n == null) return null;
        String t = n.strip();
        if (t.isEmpty()) return null;
        if (t.length() > ClinicForm.MAX_NOTES) throw new SpecialtiesException(Kind.INVALID, "notes too long");
        return t;
    }

    /** Shape only (D537): an object, bounded size and nesting; values are never interpreted. */
    private static String answers(JsonNode a) {
        if (a == null || a.isNull()) return "{}";
        if (!a.isObject()) throw new SpecialtiesException(Kind.INVALID, "answers must be a JSON object");
        if (depth(a) > MAX_DEPTH) throw new SpecialtiesException(Kind.INVALID, "answers nested too deeply");
        String s = JSON.writeValueAsString(a);
        if (s.length() > ClinicForm.MAX_ANSWERS_CHARS) throw new SpecialtiesException(Kind.INVALID, "answers too large");
        return s;
    }

    private static int depth(JsonNode n) {
        int d = 0;
        if (n.isContainer()) for (JsonNode c : n.values()) d = Math.max(d, depth(c));
        return n.isContainer() ? d + 1 : 0;
    }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new SpecialtiesException(Kind.FORBIDDEN, "role not permitted");
    }
}
