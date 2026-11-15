package com.opeshealth.platform.application.forms;

import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.forms.FormRegister.*;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import tools.jackson.databind.json.JsonMapper;

/**
 * Generic form register (D500). Roles are checked first, before any body validation. Stage moves are one step forward along the
 * blueprint's stated workflow; entering the sign stage stamps the VERIFIED actor (never a client value) and the time; a signed record's
 * body is frozen. No chain audit: no action of the TypeScript AuditAction vocabulary fits these records (D503).
 */
public class FormRegisterService {
    /** Technical shape bound for the answers document (not a clinical rule). */
    public static final int MAX_ANSWERS_BYTES = 65_536;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final Spec spec;
    private final TenantScopedTransactions tx;
    private final Store store;
    private final Patients patients;
    private final IdempotencyKeys idempotency;
    private final Clock clock;

    public FormRegisterService(Spec spec, TenantScopedTransactions tx, Store store, Patients patients, IdempotencyKeys idempotency, Clock clock) {
        this.spec = spec; this.tx = tx; this.store = store; this.patients = patients; this.idempotency = idempotency; this.clock = clock;
    }

    public Spec spec() { return spec; }

    /** Role check alone, so the HTTP layer refuses a wrong role before looking at headers or body. */
    public void authorizeWrite(TenantContext ctx) { requireRole(ctx, spec.writeRoles()); }

    public FormRecord create(TenantContext ctx, CreateInput in, String idempotencyKey) {
        requireRole(ctx, spec.writeRoles());
        if (in == null) throw invalid("body is required");
        if (in.formType() == null || !spec.formTypes().contains(in.formType())) throw invalid("formType must be one of " + new java.util.TreeSet<>(spec.formTypes()));
        String answers = answers(in.answers());
        String notes = text(in.notes(), 4000, "notes");
        String formVersion = text(in.formVersion(), 64, "formVersion");
        return tx.execute(ctx, () -> {
            String hash = null;
            if (idempotencyKey != null && idempotency != null) {
                hash = IdempotencyKeys.sha256(spec.module() + "|" + in.patientId() + "|" + in.facilityId() + "|" + in.formType() + "|" + formVersion + "|" + answers + "|" + notes);
                var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
                if (prior.isPresent()) {
                    if (!prior.get().requestHash().equals(hash)) throw new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                    { var replayed = store.find(spec, ctx.tenantId(), prior.get().resultId()).orElseThrow(() -> new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key used by another resource")); requireFacility(ctx, replayed.facilityId()); return replayed; }   // D521: replay re-checks facility access
                }
            }
            String patientId = null;
            String facilityId;
            if (in.patientId() != null && !in.patientId().isBlank()) {
                PatientRef pt = patients.find(ctx, in.patientId()).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "patient not found"));
                patientId = pt.id();
                facilityId = pt.facilityId();
            } else if (spec.patientOptional().contains(in.formType())) {
                if (in.facilityId() == null || in.facilityId().isBlank()) throw invalid("facilityId is required for a form without a patient");
                facilityId = in.facilityId();
            } else {
                throw invalid("patientId is required");
            }
            requireFacility(ctx, facilityId);
            Instant now = now();
            String stage = spec.stages().isEmpty() ? null : spec.stages().get(0);
            FormRecord r = new FormRecord(UUID.randomUUID().toString(), facilityId, patientId, in.formType(), formVersion, stage, answers, notes, List.of(),
                    null, null, null, null, ctx.actorId(), now, now, 1);
            store.insert(spec, ctx.tenantId(), r);
            event(ctx, r, "created");
            if (hash != null) idempotency.remember(ctx.tenantId(), idempotencyKey, hash, r.id());
            return r;
        });
    }

    public FormRecord get(TenantContext ctx, String id) {
        requireRole(ctx, spec.readRoles());
        return tx.execute(ctx, () -> load(ctx, id));
    }

    public Page list(TenantContext ctx, Filter f, String cursor, int limit) {
        requireRole(ctx, spec.readRoles());
        if (f.formType() != null && !spec.formTypes().contains(f.formType())) throw invalid("unknown formType");
        if (f.stage() != null && !spec.stages().contains(f.stage())) throw invalid("unknown stage");
        return tx.execute(ctx, () -> store.page(spec, ctx.tenantId(), f, ctx.allowedFacilityIds(), cursor, Math.max(1, Math.min(limit, 200))));
    }

    public List<Count> counts(TenantContext ctx) {
        requireRole(ctx, spec.readRoles());
        return tx.execute(ctx, () -> store.counts(spec, ctx.tenantId(), ctx.allowedFacilityIds()));
    }

    public FormRecord update(TenantContext ctx, String id, long ifMatch, UpdateInput in) {
        requireRole(ctx, spec.writeRoles());
        if (in == null) throw invalid("body is required");
        String answers = answers(in.answers());
        String notes = text(in.notes(), 4000, "notes");
        return tx.execute(ctx, () -> {
            FormRecord cur = load(ctx, id);
            if (cur.signedAt() != null) throw new Failure(Kind.STATE_CONFLICT, "a signed record cannot be edited");
            FormRecord next = copy(cur, cur.stage(), answers, notes, cur.signatories(), null, null, null, null);
            return save(ctx, cur, next, ifMatch, "updated");
        });
    }

    /** Moves to the next stage of the blueprint workflow (exactly one step forward). */
    public FormRecord advance(TenantContext ctx, String id, long ifMatch, String toStage, List<Signatory> signatories) {
        boolean signing = toStage != null && toStage.equals(spec.signStage());
        requireRole(ctx, signing ? spec.signRoles() : spec.writeRoles());
        if (spec.stages().isEmpty()) throw new Failure(Kind.NOT_FOUND, "this register has no workflow");
        if (toStage == null || !spec.stages().contains(toStage)) throw invalid("toStage must be one of " + spec.stages());
        List<Signatory> named = signatories == null ? List.of() : List.copyOf(signatories);
        if (!named.isEmpty() && (!signing || spec.signatoryRoles().isEmpty())) throw invalid("signatories are only accepted on the sign stage of this register");
        if (signing && !spec.signatoryRoles().isEmpty() && named.isEmpty()) throw invalid("at least one signatory (" + new java.util.TreeSet<>(spec.signatoryRoles()) + ") is required to sign");
        for (Signatory s : named) {
            if (s == null || s.role() == null || !spec.signatoryRoles().contains(s.role())) throw invalid("signatory role must be one of " + new java.util.TreeSet<>(spec.signatoryRoles()));
            if (s.name() == null || s.name().isBlank() || s.name().length() > 200) throw invalid("signatory name is required (max 200)");
        }
        return tx.execute(ctx, () -> {
            FormRecord cur = load(ctx, id);
            if (cur.withdrawnAt() != null) throw new Failure(Kind.STATE_CONFLICT, "record was withdrawn");
            int at = spec.stages().indexOf(cur.stage());
            if (spec.stages().indexOf(toStage) != at + 1) throw new Failure(Kind.STATE_CONFLICT, "next stage from " + cur.stage() + " is " + (at + 1 < spec.stages().size() ? spec.stages().get(at + 1) : "none"));
            Instant now = now();
            FormRecord next = signing
                    ? copy(cur, toStage, cur.answersJson(), cur.notes(), named, ctx.actorId(), now, null, null)
                    : copy(cur, toStage, cur.answersJson(), cur.notes(), cur.signatories(), cur.signedByActor(), cur.signedAt(), null, null);
            return save(ctx, cur, next, ifMatch, signing ? "signed" : "stage_changed");
        });
    }

    /** Withdrawal of a signed record (consent: "withdrawal possible"); stamps the verified actor and time. */
    public FormRecord withdraw(TenantContext ctx, String id, long ifMatch, String reason) {
        requireRole(ctx, spec.writeRoles());
        if (!spec.withdrawable()) throw new Failure(Kind.NOT_FOUND, "this register has no withdrawal");
        String why = text(reason, 4000, "reason");
        return tx.execute(ctx, () -> {
            FormRecord cur = load(ctx, id);
            if (cur.signedAt() == null) throw new Failure(Kind.STATE_CONFLICT, "only a signed record can be withdrawn");
            if (cur.withdrawnAt() != null) throw new Failure(Kind.STATE_CONFLICT, "record already withdrawn");
            String notes = why == null ? cur.notes() : (cur.notes() == null ? "" : cur.notes() + "\n") + "Withdrawal: " + why;
            FormRecord next = copy(cur, cur.stage(), cur.answersJson(), notes, cur.signatories(), cur.signedByActor(), cur.signedAt(), ctx.actorId(), now());
            return save(ctx, cur, next, ifMatch, "withdrawn");
        });
    }

    private FormRecord save(TenantContext ctx, FormRecord cur, FormRecord next, long ifMatch, String what) {
        if (cur.version() != ifMatch) throw new Failure(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + cur.version());
        if (!store.update(spec, ctx.tenantId(), next, ifMatch)) throw new Failure(Kind.VERSION_CONFLICT, "record changed concurrently");
        event(ctx, next, what);
        return next;
    }

    private FormRecord copy(FormRecord c, String stage, String answers, String notes, List<Signatory> sig, String signedBy, Instant signedAt, String withdrawnBy, Instant withdrawnAt) {
        return new FormRecord(c.id(), c.facilityId(), c.patientId(), c.formType(), c.formVersion(), stage, answers, notes, sig,
                signedBy != null ? signedBy : c.signedByActor(), signedAt != null ? signedAt : c.signedAt(),
                withdrawnBy != null ? withdrawnBy : c.withdrawnByActor(), withdrawnAt != null ? withdrawnAt : c.withdrawnAt(),
                c.createdByActor(), c.createdAt(), now(), c.version() + 1);
    }

    private FormRecord load(TenantContext ctx, String id) {
        FormRecord r = store.find(spec, ctx.tenantId(), id).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "record not found"));
        requireFacility(ctx, r.facilityId());
        return r;
    }

    /** Ids and type/stage only: no answers or notes leave the module in events. */
    private void event(TenantContext ctx, FormRecord r, String what) {
        String payload = "{\"id\":\"" + r.id() + "\",\"patientId\":" + (r.patientId() == null ? "null" : "\"" + r.patientId() + "\"") + ",\"formType\":\"" + r.formType()
                + "\",\"stage\":" + (r.stage() == null ? "null" : "\"" + r.stage() + "\"") + ",\"version\":" + r.version() + "}";
        store.publish(ctx, r.facilityId(), spec.aggregateType(), r.id(), spec.eventPrefix() + "." + what, payload);
    }

    private static String answers(Map<String, Object> answers) {
        if (answers == null) return "{}";
        for (String k : answers.keySet()) if (k == null || k.isBlank() || k.length() > 100) throw invalid("answers keys must be non-blank (max 100 chars)");
        String json = JSON.writeValueAsString(answers);
        if (json.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > MAX_ANSWERS_BYTES) throw invalid("answers too large");
        return json;
    }

    private static String text(String v, int max, String what) {
        if (v == null) return null;
        if (v.length() > max) throw invalid(what + " too long (max " + max + ")");
        return v.isBlank() ? null : v;
    }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    private static Failure invalid(String m) { return new Failure(Kind.INVALID, m); }

    private static void requireFacility(TenantContext ctx, String facilityId) {
        if (!ctx.canAccessFacility(facilityId)) throw new Failure(Kind.FACILITY_FORBIDDEN, "facility not allowed");
    }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new Failure(Kind.FORBIDDEN, "role not permitted");
    }
}
