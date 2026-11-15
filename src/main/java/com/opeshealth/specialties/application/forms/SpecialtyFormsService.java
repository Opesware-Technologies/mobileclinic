package com.opeshealth.specialties.application.forms;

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
import com.opeshealth.specialties.domain.forms.SpecialtyForms;
import com.opeshealth.specialties.domain.forms.SpecialtyForms.FormRecord;
import com.opeshealth.specialties.domain.forms.SpecialtyForms.FormValidationException;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Records, reads, revises and counts the blueprint forms of ONE specialty module (Pass 11a, D524). The answers object is validated for
 * shape only (a JSON object, bounded size); nothing is computed from it. Role check always precedes body validation.
 */
public class SpecialtyFormsService {
    public static final int MAX_ANSWERS_CHARS = 65_536;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    public record FormInput(String patientId, String facilityId, String formType, String notes, JsonNode answers, String regimenId) {}
    public record Revision(String notes, JsonNode answers, String regimenId) {}

    private final SpecialtyModule module;
    private final TenantScopedTransactions tx;
    private final SpecialtyFormsRepository repo;
    private final PatientDirectory patients;
    private final SpecialtiesEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private RegimenReferences regimens = RegimenReferences.NONE;
    private AuditRecorder audit = AuditRecorder.NONE;

    public SpecialtyFormsService(SpecialtyModule module, TenantScopedTransactions tx, SpecialtyFormsRepository repo, PatientDirectory patients, SpecialtiesEvents events,
                                 IdempotencyKeys idempotency, Clock clock) {
        this.module = module; this.tx = tx; this.repo = repo; this.patients = patients; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    public SpecialtyFormsService withAudit(AuditRecorder audit) { this.audit = Objects.requireNonNull(audit, "audit"); return this; }
    public SpecialtyFormsService withRegimens(RegimenReferences regimens) { this.regimens = Objects.requireNonNull(regimens, "regimens"); return this; }
    public SpecialtyModule module() { return module; }

    public FormRecord create(TenantContext ctx, FormInput in, String idempotencyKey) {
        requireRole(ctx, SpecialtyModule.WRITE_ROLES);
        if (idempotencyKey == null || idempotencyKey.isBlank()) throw new SpecialtiesException(Kind.INVALID, "Idempotency-Key header is required");
        if (in == null) throw new SpecialtiesException(Kind.INVALID, "body is required");
        String answers = answers(in.answers());
        try { SpecialtyForms.requireKnownType(module.formTypes(), in.formType()); } catch (FormValidationException e) { throw new SpecialtiesException(Kind.INVALID, e.getMessage()); }
        return tx.execute(ctx, () -> {
            String hash = null;
            if (idempotency != null) {
                hash = IdempotencyKeys.sha256(module.key() + "-form|" + in.patientId() + "|" + in.facilityId() + "|" + in.formType() + "|" + in.notes() + "|" + answers + "|" + in.regimenId());
                var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw new SpecialtiesException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    FormRecord replay = repo.find(module, ctx.tenantId(), prior.get().resultId()).orElseThrow();
                    requireFacility(ctx, replay.facilityId());   // replay re-checks facility access
                    return replay;
                }
            }
            String facilityId;
            String patientId;
            if (module.facilityLevelTypes().contains(in.formType())) {
                if (in.patientId() != null) throw new SpecialtiesException(Kind.INVALID, "patientId is not used for formType " + in.formType());
                if (in.facilityId() == null || in.facilityId().isBlank()) throw new SpecialtiesException(Kind.INVALID, "facilityId is required for formType " + in.formType());
                if (!ctx.canAccessFacility(in.facilityId())) throw new SpecialtiesException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
                facilityId = in.facilityId();
                patientId = null;
            } else {
                if (in.patientId() == null || in.patientId().isBlank()) throw new SpecialtiesException(Kind.INVALID, "patientId is required");
                PatientSummary pt = patients.find(ctx, in.patientId()).orElseThrow(() -> new SpecialtiesException(Kind.NOT_FOUND, "patient not found"));
                facilityId = pt.facilityId();
                patientId = pt.id();
            }
            String regimenId = regimen(ctx, in.regimenId());
            FormRecord r;
            try {
                Instant now = now();
                r = new FormRecord(UUID.randomUUID().toString(), facilityId, patientId, in.formType(), in.notes(), answers, regimenId, ctx.actorId(), now, ctx.actorId(), now, 1);
            } catch (FormValidationException e) {
                throw new SpecialtiesException(Kind.INVALID, e.getMessage());
            }
            repo.insert(module, ctx.tenantId(), r);
            events.publish(ctx, r.facilityId(), r.id(), module.aggregateType(), module.event("created"), payload(r));
            if (patientId != null) audit.record(ctx, r.facilityId(), "CREATE_ENCOUNTER", r.id(), "Recorded " + module.key() + " form " + r.formType() + ", record " + r.id());
            if (hash != null) idempotency.remember(ctx.tenantId(), idempotencyKey, hash, r.id());
            return r;
        });
    }

    public FormRecord update(TenantContext ctx, String id, Long expectedVersion, Revision in) {
        requireRole(ctx, SpecialtyModule.WRITE_ROLES);
        if (expectedVersion == null) throw new SpecialtiesException(Kind.INVALID, "If-Match header (record version) is required");
        if (in == null) throw new SpecialtiesException(Kind.INVALID, "body is required");
        String answers = answers(in.answers());
        return tx.execute(ctx, () -> {
            FormRecord cur = repo.find(module, ctx.tenantId(), id).orElseThrow(() -> new SpecialtiesException(Kind.NOT_FOUND, "record not found"));
            requireFacility(ctx, cur.facilityId());
            if (cur.version() != expectedVersion) throw new SpecialtiesException(Kind.PRECONDITION_FAILED, "version mismatch (current " + cur.version() + ")");
            FormRecord next;
            try {
                next = cur.revise(in.notes(), answers, regimen(ctx, in.regimenId()), ctx.actorId(), now());
            } catch (FormValidationException e) {
                throw new SpecialtiesException(Kind.INVALID, e.getMessage());
            }
            if (!repo.update(module, ctx.tenantId(), next, expectedVersion)) throw new SpecialtiesException(Kind.PRECONDITION_FAILED, "version mismatch");
            // no TypeScript AuditAction fits a revision of a specialty form, so no chain entry (D525); the outbox event records it
            events.publish(ctx, next.facilityId(), next.id(), module.aggregateType(), module.event("updated"), payload(next));
            return next;
        });
    }

    public FormRecord get(TenantContext ctx, String id) {
        requireRole(ctx, SpecialtyModule.READ_ROLES);
        return tx.execute(ctx, () -> {
            FormRecord r = repo.find(module, ctx.tenantId(), id).orElseThrow(() -> new SpecialtiesException(Kind.NOT_FOUND, "record not found"));
            requireFacility(ctx, r.facilityId());
            return r;
        });
    }

    public Page<FormRecord> list(TenantContext ctx, String patientId, String formType, String cursor, int limit) {
        requireRole(ctx, SpecialtyModule.READ_ROLES);
        if (formType != null && !module.formTypes().contains(formType)) throw new SpecialtiesException(Kind.INVALID, "unknown formType");
        if (cursor != null && !cursor.isBlank() && !cursor.matches("[A-Za-z0-9_-]{1,400}")) throw new SpecialtiesException(Kind.INVALID, "invalid cursor");
        try {
            return tx.execute(ctx, () -> repo.list(module, ctx.tenantId(), patientId, formType, ctx.allowedFacilityIds(), cursor, Math.max(1, Math.min(limit, 200))));
        } catch (IllegalArgumentException | ArrayIndexOutOfBoundsException | java.time.format.DateTimeParseException e) {
            throw new SpecialtiesException(Kind.INVALID, "invalid cursor");
        }
    }

    /** Blueprint staff report "patients seen, procedures or sessions completed": counts only, in the caller's facility scope, [from, to). */
    public SpecialtyFormsRepository.Activity activity(TenantContext ctx, Instant from, Instant to) {
        requireRole(ctx, SpecialtyModule.READ_ROLES);
        if (from == null || to == null || !from.isBefore(to)) throw new SpecialtiesException(Kind.INVALID, "from and to are required and from must be before to");
        if (ChronoUnit.DAYS.between(from, to) > 366) throw new SpecialtiesException(Kind.INVALID, "period longer than 366 days");
        return tx.execute(ctx, () -> repo.activity(module, ctx.tenantId(), from, to, ctx.allowedFacilityIds()));
    }

    /** Same report from inclusive UTC dates (ISO yyyy-MM-dd) as sent over HTTP; parsed only AFTER the role check. */
    public SpecialtyFormsRepository.Activity activity(TenantContext ctx, String fromDate, String toDate) {
        requireRole(ctx, SpecialtyModule.READ_ROLES);
        java.time.LocalDate f = date(fromDate, "from");
        java.time.LocalDate t = date(toDate, "to");
        return activity(ctx, f == null ? null : f.atStartOfDay(java.time.ZoneOffset.UTC).toInstant(), t == null ? null : t.plusDays(1).atStartOfDay(java.time.ZoneOffset.UTC).toInstant());
    }

    private static java.time.LocalDate date(String v, String what) {
        if (v == null) return null;
        try { return java.time.LocalDate.parse(v); } catch (java.time.format.DateTimeParseException e) { throw new SpecialtiesException(Kind.INVALID, "invalid " + what); }
    }

    private String regimen(TenantContext ctx, String regimenId) {
        if (regimenId == null || regimenId.isBlank()) return null;
        if (!module.regimenLinked()) throw new SpecialtiesException(Kind.INVALID, "regimenId is not used by this module");
        if (!regimens.activeExists(ctx.tenantId(), regimenId)) throw new SpecialtiesException(Kind.INVALID, "regimenId is not an active entry of the clinic regimen catalogue");
        return regimenId;
    }

    private static String answers(JsonNode n) {
        if (n == null || n.isNull()) return "{}";
        if (!n.isObject()) throw new SpecialtiesException(Kind.INVALID, "answers must be a JSON object");
        String s;
        try { s = JSON.writeValueAsString(n); } catch (JacksonException e) { throw new SpecialtiesException(Kind.INVALID, "answers is not valid JSON"); }
        if (s.length() > MAX_ANSWERS_CHARS) throw new SpecialtiesException(Kind.INVALID, "answers too large (max " + MAX_ANSWERS_CHARS + " characters)");
        return s;
    }

    /** Ids and the form code only: no clinical values leave the module in events. */
    private String payload(FormRecord r) {
        return "{\"recordId\":\"" + r.id() + "\",\"formType\":\"" + r.formType() + "\",\"patientId\":" + (r.patientId() == null ? "null" : "\"" + r.patientId() + "\"") + ",\"version\":" + r.version() + "}";
    }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    private static void requireFacility(TenantContext ctx, String facilityId) {
        if (!ctx.canAccessFacility(facilityId)) throw new SpecialtiesException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
    }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new SpecialtiesException(Kind.FORBIDDEN, "role not permitted");
    }
}
