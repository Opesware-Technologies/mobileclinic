package com.opeshealth.sports_pain_integrative.application;

import com.opeshealth.sports_pain_integrative.domain.SportsPainIntegrative.*;
import com.opeshealth.sports_pain_integrative.domain.SportsPainIntegrativeInstruments;
import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Module 37 Sports medicine, pain and integrative care (D5370). Role is checked before the body; the tenant by RLS; the facility on every call and on every idempotent replay; creation is idempotent (Idempotency-Key),
 * review is guarded by If-Match; every write is audited with ids and codes only (never the inputs or a patient name). The score and band are computed server side from a
 * published standard ({@link SportsPainIntegrativeInstruments}); a client value for them is never accepted.
 */
public class SportsPainIntegrativeService {
    /** Placeholder roles (docs/CLINICAL_REVIEW_TODO.md): to be confirmed by the clinic owner. */
    public static final Set<String> WRITE_ROLES = Set.of("clinician");
    public static final Set<String> READ_ROLES = Set.of("admin", "clinician");
    public static final Set<String> REVIEW_ROLES = Set.of("clinician");

    /** Resolves a patient through patient_access's public application API. */
    public interface PatientLookup { Optional<PatientSummary> find(TenantContext ctx, String patientId); }

    public record AssessmentInput(String facilityId, String patientId, String instrument, Map<String, Object> inputs) {}

    private final TenantScopedTransactions tx;
    private final SportsPainIntegrativeRepository repo;
    private final PatientLookup patients;
    private final SportsPainIntegrativeEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private AuditRecorder audit = AuditRecorder.NONE;

    public SportsPainIntegrativeService(TenantScopedTransactions tx, SportsPainIntegrativeRepository repo, PatientLookup patients, SportsPainIntegrativeEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.patients = patients; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    public SportsPainIntegrativeService withAudit(AuditRecorder audit) { this.audit = java.util.Objects.requireNonNull(audit, "audit"); return this; }

    public void authorizeRead(TenantContext ctx) { requireRole(ctx, READ_ROLES); }
    public void authorizeWrite(TenantContext ctx) { requireRole(ctx, WRITE_ROLES); }
    public void authorizeReview(TenantContext ctx) { requireRole(ctx, REVIEW_ROLES); }

    /** The published rules this module applies, with their standard and edition (the owner's verification list). */
    public List<Rule> standards(TenantContext ctx) {
        requireRole(ctx, java.util.stream.Stream.concat(READ_ROLES.stream(), WRITE_ROLES.stream()).collect(java.util.stream.Collectors.toSet()));
        return SportsPainIntegrativeInstruments.ALL.values().stream().map(SportsPainIntegrativeInstruments.Instrument::rule).toList();
    }

    public Assessment record(TenantContext ctx, AssessmentInput in, String idempotencyKey) {
        requireRole(ctx, WRITE_ROLES);
        if (idempotencyKey == null || idempotencyKey.isBlank()) throw invalid("Idempotency-Key header is required");
        if (in == null) throw invalid("body is required");
        String facility = text(in.facilityId(), 64, "facilityId");
        String code = text(in.instrument(), 80, "instrument");
        var instrument = SportsPainIntegrativeInstruments.ALL.get(code);
        if (instrument == null) throw invalid("unknown instrument " + code);
        Evaluation e;
        try { e = instrument.evaluate(in.inputs()); } catch (IllegalArgumentException ex) { throw invalid(ex.getMessage()); }
        String patientId = in.patientId() == null || in.patientId().isBlank() ? null : in.patientId();
        if (patientId == null) throw invalid("patientId is required");
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("sports_pain_integrative|" + in);
            var prior = idempotency.find(ctx.tenantId(), idempotencyKey);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                Assessment replayed = repo.find(ctx.tenantId(), prior.get().resultId(), false).orElseThrow(() -> new Failure(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key used by another resource"));
                requireFacility(ctx, replayed.facilityId());                                       // facility re-check on replay
                return replayed;
            }
            requireFacility(ctx, facility);
            if (patientId != null) {
                var pt = patients.find(ctx, patientId).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "patient not found"));
                if (!pt.facilityId().equals(facility)) throw invalid("the patient belongs to another facility");
            }
            Instant now = now();
            Assessment a = new Assessment(UUID.randomUUID().toString(), facility, patientId, code, in.inputs(), e.score(), e.band(), e.flags(), e.details(), instrument.rule().edition(), Status.RECORDED,
                    ctx.actorId(), now, null, null, null, now, 1);
            repo.insert(ctx.tenantId(), a);
            audit.record(ctx, facility, "GENERATE_DOCUMENT", a.id(), "Sports medicine, pain and integrative care assessment " + a.id() + " (" + code + ", band " + a.band() + ", " + a.flags().size() + " flag(s))");
            publish(ctx, a, "recorded");
            idempotency.remember(ctx.tenantId(), idempotencyKey, hash, a.id());
            return a;
        });
    }

    public Assessment get(TenantContext ctx, String id) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> load(ctx, id, false));
    }

    public SportsPainIntegrativeRepository.Page list(TenantContext ctx, String instrument, Status status, String patientId, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.page(ctx.tenantId(), instrument, status, patientId, ctx.allowedFacilityIds(), cursor, Math.max(1, Math.min(limit, 200))));
    }

    /** recorded -> reviewed, once. A flagged assessment needs a review note. */
    public Assessment review(TenantContext ctx, String id, Long ifMatch, String note) {
        requireRole(ctx, REVIEW_ROLES);
        if (ifMatch == null) throw invalid("If-Match header is required");
        String n = note == null || note.isBlank() ? null : text(note, 2000, "note");
        return tx.execute(ctx, () -> {
            Assessment cur = load(ctx, id, true);
            if (cur.version() != ifMatch) throw new Failure(Kind.VERSION_CONFLICT, "If-Match does not match the current version " + cur.version());
            if (cur.status() != Status.RECORDED) throw new Failure(Kind.STATE_CONFLICT, "the assessment was already reviewed");
            if (!cur.flags().isEmpty() && n == null) throw invalid("a review note is required for a flagged assessment");
            Assessment next = cur.reviewed(ctx.actorId(), now(), n);
            if (!repo.markReviewed(ctx.tenantId(), next, ifMatch)) throw new Failure(Kind.VERSION_CONFLICT, "assessment changed concurrently");
            audit.record(ctx, cur.facilityId(), "GENERATE_DOCUMENT", id, "Sports medicine, pain and integrative care assessment " + id + " reviewed");
            publish(ctx, next, "reviewed");
            return next;
        });
    }

    // ---- helpers ------------------------------------------------------------------------------------------------------------------
    private Assessment load(TenantContext ctx, String id, boolean forUpdate) {
        Assessment a = repo.find(ctx.tenantId(), id, forUpdate).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "assessment not found"));
        requireFacility(ctx, a.facilityId());
        return a;
    }

    private void publish(TenantContext ctx, Assessment a, String what) {
        events.publish(ctx, a.facilityId(), a.id(), "sports_pain_integrative.assessment." + what,
                "{\"assessmentId\":\"" + a.id() + "\",\"instrument\":\"" + a.instrument() + "\",\"band\":\"" + a.band() + "\",\"flags\":" + a.flags().size() + ",\"event\":\"" + what + "\"}");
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
