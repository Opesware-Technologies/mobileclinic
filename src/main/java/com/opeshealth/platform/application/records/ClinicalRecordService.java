package com.opeshealth.platform.application.records;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.records.ClinicalRecordException.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Generic, configurable clinical record service (Pass 11a, D512-D513): create / get / list / update (If-Match) and, only where the blueprint lists states,
 * a forward-only transition to the next listed state. It computes nothing clinical: answers are stored as entered (JSON object, shape-checked only).
 */
public class ClinicalRecordService {
    public static final int MAX_ANSWERS_CHARS = 65_536;
    public static final int MAX_TEXT = 4_000;

    public record CreateInput(String kind, String patientId, String linkedPatientId, String facilityId, String reference, JsonNode answers, String notes) {}
    public record UpdateInput(String reference, JsonNode answers, String notes) {}
    public record TransitionInput(String to, String outcome, Instant outcomeAt) {}

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final ClinicalRecordSpec spec;
    private final TenantScopedTransactions tx;
    private final ClinicalRecordStore store;
    private final RecordPatients patients;
    private final RecordEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private AuditRecorder audit = AuditRecorder.NONE;

    public ClinicalRecordService(ClinicalRecordSpec spec, TenantScopedTransactions tx, ClinicalRecordStore store, RecordPatients patients, RecordEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.spec = Objects.requireNonNull(spec); this.tx = tx; this.store = store; this.patients = patients; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    /** Wires the audit trail (D250). Returns this service. */
    public ClinicalRecordService withAudit(AuditRecorder audit) {
        this.audit = Objects.requireNonNull(audit, "audit");
        return this;
    }

    public ClinicalRecordSpec spec() { return spec; }

    /** Role gate for readers; controllers call it before parsing the body. */
    public void requireRead(TenantContext ctx) { requireRole(ctx, spec.readRoles()); }

    /** Role gate for writers; controllers call it before parsing the body. */
    public void requireWrite(TenantContext ctx) { requireRole(ctx, spec.writeRoles()); }

    public ClinicalRecord create(TenantContext ctx, CreateInput in, String idempotencyKey) {
        requireWrite(ctx);
        Objects.requireNonNull(in, "input");
        return tx.execute(ctx, () -> {
            String key = idempotencyKey == null ? null : spec.aggregateType() + ":" + idempotencyKey;
            String hash = null;
            if (key != null && idempotency != null) {
                hash = IdempotencyKeys.sha256(spec.aggregateType() + "|" + in.kind() + "|" + in.patientId() + "|" + in.linkedPatientId() + "|" + in.facilityId() + "|" + in.reference() + "|" + in.answers() + "|" + in.notes());
                var prior = idempotency.find(ctx.tenantId(), key);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw new ClinicalRecordException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    return load(ctx, prior.get().resultId());   // replay re-checks facility access (facility scope is app-enforced, not RLS)
                }
            }
            String kind = requireKind(in.kind());
            String reference = text(in.reference(), "reference", 120);
            if (spec.referenceRequired() && reference == null) throw new ClinicalRecordException(Kind.INVALID, "reference is required");
            String answers = answers(in.answers());
            String notes = text(in.notes(), "notes", MAX_TEXT);
            String patientId = null;
            String facilityId;
            if (in.patientId() != null && !in.patientId().isBlank()) {
                var pt = patients.find(ctx, in.patientId()).orElseThrow(() -> new ClinicalRecordException(Kind.NOT_FOUND, "patient not found"));
                patientId = pt.id();
                facilityId = pt.facilityId();
            } else {
                if (spec.patientRequired()) throw new ClinicalRecordException(Kind.INVALID, "patientId is required");
                facilityId = text(in.facilityId(), "facilityId", 64);
                if (facilityId == null) throw new ClinicalRecordException(Kind.INVALID, "facilityId is required when no patient is named");
            }
            if (!ctx.canAccessFacility(facilityId)) throw new ClinicalRecordException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            String linked = null;
            if (in.linkedPatientId() != null && !in.linkedPatientId().isBlank()) {
                if (!spec.linkedPatientAllowed()) throw new ClinicalRecordException(Kind.INVALID, "linkedPatientId is not supported here");
                linked = patients.find(ctx, in.linkedPatientId()).orElseThrow(() -> new ClinicalRecordException(Kind.NOT_FOUND, "linked patient not found")).id();
                if (linked.equals(patientId)) throw new ClinicalRecordException(Kind.INVALID, "linkedPatientId must differ from patientId");
            }
            Instant now = now();
            String status = spec.hasWorkflow() ? spec.states().get(0) : null;
            var r = new ClinicalRecord(UUID.randomUUID().toString(), facilityId, patientId, linked, kind, reference, status, null, null, answers, notes, ctx.actorId(), now, ctx.actorId(), now, 1);
            if (!store.insert(spec.table(), ctx.tenantId(), r)) throw new ClinicalRecordException(Kind.DUPLICATE, "a record with this reference already exists");
            events.publish(ctx, facilityId, r.id(), spec.aggregateType(), spec.eventPrefix() + ".created", payload(r));
            if (spec.createAuditAction() != null) audit.record(ctx, facilityId, spec.createAuditAction(), r.id(), "Created " + spec.aggregateType() + " " + r.id());
            if (hash != null) idempotency.remember(ctx.tenantId(), key, hash, r.id());
            return r;
        });
    }

    public ClinicalRecord get(TenantContext ctx, String id) {
        requireRead(ctx);
        return tx.execute(ctx, () -> load(ctx, id));
    }

    public ClinicalRecordStore.Page list(TenantContext ctx, String kind, String patientId, String status, String cursor, int limit) {
        requireRead(ctx);
        if (kind != null) requireKind(kind);
        if (status != null && !spec.states().contains(status)) throw new ClinicalRecordException(Kind.INVALID, "invalid status");
        if (cursor != null && !cursor.isBlank() && !cursor.matches("[A-Za-z0-9_-]{1,400}")) throw new ClinicalRecordException(Kind.INVALID, "invalid cursor");
        return tx.execute(ctx, () -> {
            try {
                return store.page(spec.table(), ctx.tenantId(), new ClinicalRecordStore.Filter(kind, patientId, status), ctx.allowedFacilityIds(), cursor, Math.max(1, Math.min(limit, 200)));
            } catch (IllegalArgumentException | java.time.format.DateTimeParseException | ArrayIndexOutOfBoundsException e) {
                throw new ClinicalRecordException(Kind.INVALID, "invalid cursor");
            }
        });
    }

    public ClinicalRecord update(TenantContext ctx, String id, long expectedVersion, UpdateInput in) {
        requireWrite(ctx);
        Objects.requireNonNull(in, "input");
        return tx.execute(ctx, () -> {
            ClinicalRecord cur = load(ctx, id);
            String reference = in.reference() == null ? cur.reference() : text(in.reference(), "reference", 120);
            if (spec.referenceRequired() && reference == null) throw new ClinicalRecordException(Kind.INVALID, "reference is required");
            String answers = in.answers() == null ? cur.answersJson() : answers(in.answers());
            String notes = in.notes() == null ? cur.notes() : text(in.notes(), "notes", MAX_TEXT);
            var next = new ClinicalRecord(cur.id(), cur.facilityId(), cur.patientId(), cur.linkedPatientId(), cur.kind(), reference, cur.status(), cur.outcome(), cur.outcomeAt(), answers, notes,
                    cur.recordedBy(), cur.recordedAt(), ctx.actorId(), now(), expectedVersion + 1);
            save(ctx, next, expectedVersion);
            events.publish(ctx, next.facilityId(), next.id(), spec.aggregateType(), spec.eventPrefix() + ".updated", payload(next));
            return next;
        });
    }

    /** Moves to the next blueprint-listed state only (no skipping, no going back); the last state requires a blueprint-listed outcome and its time. */
    public ClinicalRecord transition(TenantContext ctx, String id, long expectedVersion, TransitionInput in) {
        requireWrite(ctx);
        if (!spec.hasWorkflow()) throw new ClinicalRecordException(Kind.NOT_FOUND, "this record type has no workflow");
        Objects.requireNonNull(in, "input");
        return tx.execute(ctx, () -> {
            ClinicalRecord cur = load(ctx, id);
            int at = spec.states().indexOf(cur.status());
            if (at < 0 || at == spec.states().size() - 1) throw new ClinicalRecordException(Kind.INVALID, "record is already in its final state");
            String expected = spec.states().get(at + 1);
            if (!expected.equals(in.to())) throw new ClinicalRecordException(Kind.INVALID, "next state must be " + expected);
            boolean last = at + 1 == spec.states().size() - 1;
            String outcome = null;
            Instant outcomeAt = null;
            if (last && !spec.outcomes().isEmpty()) {
                if (in.outcome() == null || !spec.outcomes().contains(in.outcome())) throw new ClinicalRecordException(Kind.INVALID, "outcome must be one of " + new java.util.TreeSet<>(spec.outcomes()));
                outcome = in.outcome();
                outcomeAt = in.outcomeAt() == null ? now() : in.outcomeAt().truncatedTo(ChronoUnit.MICROS);
            } else if (in.outcome() != null) {
                throw new ClinicalRecordException(Kind.INVALID, "outcome is only recorded on the final state");
            }
            var next = new ClinicalRecord(cur.id(), cur.facilityId(), cur.patientId(), cur.linkedPatientId(), cur.kind(), cur.reference(), expected, outcome, outcomeAt, cur.answersJson(), cur.notes(),
                    cur.recordedBy(), cur.recordedAt(), ctx.actorId(), now(), expectedVersion + 1);
            save(ctx, next, expectedVersion);
            events.publish(ctx, next.facilityId(), next.id(), spec.aggregateType(), spec.eventPrefix() + ".transitioned", payload(next));
            return next;
        });
    }

    private void save(TenantContext ctx, ClinicalRecord next, long expectedVersion) {
        if (!store.update(spec.table(), ctx.tenantId(), next, expectedVersion)) throw new ClinicalRecordException(Kind.VERSION_CONFLICT, "record was changed by someone else (version mismatch)");
    }

    private ClinicalRecord load(TenantContext ctx, String id) {
        ClinicalRecord r = store.find(spec.table(), ctx.tenantId(), id).orElseThrow(() -> new ClinicalRecordException(Kind.NOT_FOUND, "record not found"));
        if (!ctx.canAccessFacility(r.facilityId())) throw new ClinicalRecordException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        return r;
    }

    /** Ids, kind and workflow state only: no answers, notes or other clinical content leave the module. */
    private String payload(ClinicalRecord r) {
        var o = JSON.createObjectNode().put("recordId", r.id()).put("kind", r.kind());
        if (r.patientId() != null) o.put("patientId", r.patientId());
        if (r.status() != null) o.put("status", r.status());
        if (r.outcome() != null) o.put("outcome", r.outcome());
        o.put("version", r.version());
        return o.toString();
    }

    private String requireKind(String kind) {
        if (kind == null || !spec.kinds().contains(kind)) throw new ClinicalRecordException(Kind.INVALID, "kind must be one of the configured form kinds");
        return kind;
    }

    private static String answers(JsonNode n) {
        if (n == null || n.isNull()) return "{}";
        if (!n.isObject()) throw new ClinicalRecordException(Kind.INVALID, "answers must be a JSON object");
        String s;
        try { s = JSON.writeValueAsString(n); } catch (JacksonException e) { throw new ClinicalRecordException(Kind.INVALID, "answers are not valid JSON"); }
        if (s.length() > MAX_ANSWERS_CHARS) throw new ClinicalRecordException(Kind.INVALID, "answers are too large");
        return s;
    }

    private static String text(String v, String what, int max) {
        if (v == null || v.isBlank()) return null;
        String t = v.trim();
        if (t.length() > max) throw new ClinicalRecordException(Kind.INVALID, what + " is too long");
        return t;
    }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    private static void requireRole(TenantContext ctx, java.util.Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new ClinicalRecordException(Kind.FORBIDDEN, "role not permitted");
    }
}
