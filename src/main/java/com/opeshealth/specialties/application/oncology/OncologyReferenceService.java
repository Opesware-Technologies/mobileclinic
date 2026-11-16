package com.opeshealth.specialties.application.oncology;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.specialties.application.PatientDirectory;
import com.opeshealth.specialties.application.SpecialtiesEvents;
import com.opeshealth.specialties.application.SpecialtiesException;
import com.opeshealth.specialties.application.SpecialtiesException.Kind;
import com.opeshealth.specialties.application.SpecialtiesRepository.Page;
import com.opeshealth.specialties.application.oncology.OncologyReferenceRepository.*;
import com.opeshealth.specialties.domain.oncology.OncologyReference;
import com.opeshealth.specialties.domain.oncology.OncologyReference.Rule;
import com.opeshealth.specialties.domain.oncology.OncologyReference.Term;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Module 28 oncology reference data and records (flag {@code api.oncology}): TNM stage grouping (AJCC/UICC edition recorded per record), CTCAE adverse-event grading with imported term catalogue
 * and grade bounds, ICD-O format validation. All reference data is imported by the clinic (admin) with its edition; with nothing imported the calculations answer 422 NOT_CONFIGURED.
 * Role is checked before the body; the facility on every call and on every idempotent replay of a patient record. Staging and adverse-event records are immutable (a correction is a new record).
 * Events and audit carry ids and codes only, never a patient name or the narrative.
 */
public class OncologyReferenceService {
    public static final Set<String> IMPORT_ROLES = Set.of("admin");
    public static final Set<String> READ_ROLES = Set.of("admin", "clinician");
    public static final Set<String> WRITE_ROLES = Set.of("clinician");

    public record RuleIn(String t, String n, String m, String stageGroup) {}
    public record TnmImport(String siteCode, String stagingSystem, String edition, String source, List<RuleIn> rules) {}
    public record TermIn(String code, String name, String soc, List<Integer> grades) {}
    public record CtcaeImport(String edition, String source, List<TermIn> terms) {}
    public record StagingInput(String facilityId, String patientId, String tnmReferenceId, String basis, String t, String n, String m, LocalDate stagedOn, String icdoTopography, String icdoMorphology, String note) {}
    public record AdverseEventInput(String facilityId, String patientId, String catalogueId, String termCode, Integer grade, LocalDate onsetDate, String note) {}
    public record IcdoResult(boolean valid, OncologyReference.Check topography, OncologyReference.Check morphology) {}

    private final TenantScopedTransactions tx;
    private final OncologyReferenceRepository repo;
    private final PatientDirectory patients;
    private final SpecialtiesEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private AuditRecorder audit = AuditRecorder.NONE;

    public OncologyReferenceService(TenantScopedTransactions tx, OncologyReferenceRepository repo, PatientDirectory patients, SpecialtiesEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.patients = patients; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    public OncologyReferenceService withAudit(AuditRecorder audit) { this.audit = Objects.requireNonNull(audit, "audit"); return this; }

    public void authorizeWrite(TenantContext ctx) { requireRole(ctx, WRITE_ROLES); }

    // ---- imports ------------------------------------------------------------------------------------------------------------------
    public RefSet importTnm(TenantContext ctx, TnmImport in, String key) {
        requireRole(ctx, IMPORT_ROLES);
        requireKey(key);
        if (in == null) throw invalid("body is required");
        if (in.siteCode() == null || !in.siteCode().matches("^[A-Za-z0-9][A-Za-z0-9_.-]{0,39}$")) throw invalid("siteCode must be 1-40 letters, digits, '.', '_' or '-'");
        if (!"AJCC".equals(in.stagingSystem()) && !"UICC".equals(in.stagingSystem())) throw invalid("stagingSystem must be AJCC or UICC");
        String edition = text(in.edition(), 40, "edition"), source = text(in.source(), 300, "source");
        if (in.rules() == null) throw invalid("rules are required");
        List<Rule> rules = new ArrayList<>();
        int seq = 1;
        for (RuleIn r : in.rules()) {
            if (r == null || r.t() == null || r.n() == null || r.m() == null) throw invalid("every rule needs t, n, m and stageGroup");
            rules.add(new Rule(seq++, r.t().trim(), r.n().trim(), r.m().trim(), r.stageGroup() == null ? null : r.stageGroup().trim()));
        }
        String problem = OncologyReference.validateRules(rules);
        if (problem != null) throw invalid(problem);
        String hash = IdempotencyKeys.sha256("onc-tnm|" + in.siteCode() + "|" + in.stagingSystem() + "|" + edition + "|" + source + "|" + rules);
        return tx.execute(ctx, () -> {
            var prior = idempotency.find(ctx.tenantId(), key);
            if (prior.isPresent()) return replay(ctx, prior.get(), hash);
            RefSet s = new RefSet(UUID.randomUUID().toString(), "tnm_grouping", in.siteCode(), in.stagingSystem(), edition, source, rules.size(), true, ctx.actorId(), now());
            repo.deactivateOthers(ctx.tenantId(), s.kind(), s.siteCode(), s.stagingSystem());
            repo.insertSet(ctx.tenantId(), s);
            repo.insertRules(ctx.tenantId(), s.id(), rules);
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", s.id(), "Imported TNM grouping " + s.stagingSystem() + " " + edition + " for " + s.siteCode() + " (" + rules.size() + " rules)");
            idempotency.remember(ctx.tenantId(), key, hash, s.id());
            return s;
        });
    }

    public RefSet importCtcae(TenantContext ctx, CtcaeImport in, String key) {
        requireRole(ctx, IMPORT_ROLES);
        requireKey(key);
        if (in == null) throw invalid("body is required");
        String edition = text(in.edition(), 40, "edition"), source = text(in.source(), 300, "source");
        if (in.terms() == null || in.terms().isEmpty()) throw invalid("at least 1 term is required");
        if (in.terms().size() > 5000) throw invalid("too many terms (max 5000)");
        List<Term> terms = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (TermIn t : in.terms()) {
            if (t == null || t.code() == null || !t.code().matches("^[A-Za-z0-9][A-Za-z0-9_.-]{0,39}$")) throw invalid("term code must be 1-40 letters, digits, '.', '_' or '-'");
            if (!seen.add(t.code())) throw invalid("term code " + t.code() + " is listed twice");
            String name = text(t.name(), 300, "term name");
            if (t.soc() != null && t.soc().length() > 200) throw invalid("term soc too long (max 200)");
            List<Integer> grades = OncologyReference.parseGrades(t.grades());
            if (grades == null) throw invalid("term " + t.code() + ": grades must be 1-5 distinct values in increasing order");
            terms.add(new Term(t.code(), name, t.soc() == null || t.soc().isBlank() ? null : t.soc().trim(), grades));
        }
        String hash = IdempotencyKeys.sha256("onc-ctcae|" + edition + "|" + source + "|" + terms);
        return tx.execute(ctx, () -> {
            var prior = idempotency.find(ctx.tenantId(), key);
            if (prior.isPresent()) return replay(ctx, prior.get(), hash);
            RefSet s = new RefSet(UUID.randomUUID().toString(), "ctcae_catalogue", null, null, edition, source, terms.size(), true, ctx.actorId(), now());
            repo.deactivateOthers(ctx.tenantId(), s.kind(), null, null);
            repo.insertSet(ctx.tenantId(), s);
            repo.insertTerms(ctx.tenantId(), s.id(), terms);
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", s.id(), "Imported CTCAE catalogue " + edition + " (" + terms.size() + " terms)");
            idempotency.remember(ctx.tenantId(), key, hash, s.id());
            return s;
        });
    }

    private RefSet replay(TenantContext ctx, IdempotencyKeys.Prior prior, String hash) {
        if (!prior.requestHash().equals(hash)) throw new SpecialtiesException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
        return repo.findReference(ctx.tenantId(), prior.resultId()).orElseThrow(() -> new SpecialtiesException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key used by another resource"));
    }

    public List<RefSet> list(TenantContext ctx, String kind) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.listSets(ctx.tenantId(), kind, 200));
    }

    public Page<Term> terms(TenantContext ctx, String catalogueId, String query, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        if (cursor != null && !cursor.isBlank() && !cursor.matches("[A-Za-z0-9_-]{1,400}")) throw invalid("invalid cursor");
        if (query != null && query.length() > 100) throw invalid("q too long (max 100)");
        return tx.execute(ctx, () -> {
            var set = repo.findReference(ctx.tenantId(), catalogueId).filter(s -> s.kind().equals("ctcae_catalogue")).orElseThrow(() -> new SpecialtiesException(Kind.NOT_FOUND, "catalogue not found"));
            return repo.pageTerms(ctx.tenantId(), set.id(), query == null || query.isBlank() ? null : query.trim(), cursor, Math.max(1, Math.min(limit, 200)));
        });
    }

    // ---- ICD-O format -------------------------------------------------------------------------------------------------------------
    public IcdoResult validateIcdo(TenantContext ctx, String topography, String morphology) {
        requireRole(ctx, READ_ROLES);
        if ((topography == null || topography.isBlank()) && (morphology == null || morphology.isBlank())) throw invalid("topography or morphology is required");
        var t = OncologyReference.topography(topography);
        var m = OncologyReference.morphology(morphology);
        return new IcdoResult(t.valid() && m.valid(), t, m);
    }

    // ---- TNM staging --------------------------------------------------------------------------------------------------------------
    public Staging stage(TenantContext ctx, StagingInput in, String key) {
        requireRole(ctx, WRITE_ROLES);
        requireKey(key);
        if (in == null) throw invalid("body is required");
        String facility = text(in.facilityId(), 64, "facilityId"), patientId = text(in.patientId(), 120, "patientId"), setId = text(in.tnmReferenceId(), 120, "tnmReferenceId");
        if (!"clinical".equals(in.basis()) && !"pathological".equals(in.basis())) throw invalid("basis must be clinical or pathological");
        if (!OncologyReference.category(in.t()) || !OncologyReference.category(in.n()) || !OncologyReference.category(in.m())) throw invalid("t, n and m are required (1-12 letters, digits or '+')");
        if (in.stagedOn() == null) throw invalid("stagedOn is required");
        String note = in.note() == null || in.note().isBlank() ? null : text(in.note(), 2000, "note");
        var topo = OncologyReference.topography(in.icdoTopography());
        if (!topo.valid()) throw invalid(topo.reason());
        var morph = OncologyReference.morphology(in.icdoMorphology());
        if (!morph.valid()) throw invalid(morph.reason());
        String t = in.t().trim(), n = in.n().trim(), m = in.m().trim();
        String topography = blank(in.icdoTopography()), morphology = blank(in.icdoMorphology());
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("onc-staging|" + in);
            var prior = idempotency.find(ctx.tenantId(), key);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new SpecialtiesException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                Staging replayed = repo.findStaging(ctx.tenantId(), prior.get().resultId()).orElseThrow(() -> new SpecialtiesException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key used by another resource"));
                requireFacility(ctx, replayed.facilityId());                                       // facility re-check on replay
                return replayed;
            }
            requireFacility(ctx, facility);
            requirePatient(ctx, patientId, facility);
            Instant now = now();
            if (in.stagedOn().isAfter(java.time.LocalDate.ofInstant(now, java.time.ZoneOffset.UTC).plusDays(1))) throw invalid("stagedOn cannot be in the future");
            RefSet set = repo.findReference(ctx.tenantId(), setId).filter(s -> s.kind().equals("tnm_grouping")).orElseThrow(() -> new SpecialtiesException(Kind.NOT_FOUND, "TNM reference not found"));
            String group = OncologyReference.group(repo.rules(ctx.tenantId(), set.id()), t, n, m)
                    .orElseThrow(() -> new SpecialtiesException(Kind.NOT_CONFIGURED, "the imported " + set.stagingSystem() + " " + set.edition() + " table has no stage group for T=" + t + " N=" + n + " M=" + m));
            Staging s = new Staging(UUID.randomUUID().toString(), facility, patientId, set.id(), set.stagingSystem(), set.edition(), set.siteCode(), in.basis(), t, n, m, group, topography, morphology, in.stagedOn(), note, ctx.actorId(), now);
            repo.insertStaging(ctx.tenantId(), s);
            audit.record(ctx, facility, "CREATE_ENCOUNTER", s.id(), "Recorded TNM staging " + s.id() + " (" + set.stagingSystem() + " " + set.edition() + ")");
            events.publish(ctx, facility, s.id(), "oncology_staging", "specialties.oncology.staging_recorded", "{\"stagingId\":\"" + s.id() + "\",\"edition\":\"" + set.stagingSystem() + " " + set.edition() + "\"}");
            idempotency.remember(ctx.tenantId(), key, hash, s.id());
            return s;
        });
    }

    public Staging getStaging(TenantContext ctx, String id) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> {
            Staging s = repo.findStaging(ctx.tenantId(), id).orElseThrow(() -> new SpecialtiesException(Kind.NOT_FOUND, "staging record not found"));
            requireFacility(ctx, s.facilityId());
            return s;
        });
    }

    public Page<Staging> listStaging(TenantContext ctx, String patientId, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        checkCursor(cursor);
        return tx.execute(ctx, () -> repo.pageStaging(ctx.tenantId(), blank(patientId), ctx.allowedFacilityIds(), cursor, Math.max(1, Math.min(limit, 200))));
    }

    // ---- CTCAE adverse events -----------------------------------------------------------------------------------------------------
    public AdverseEvent recordAdverseEvent(TenantContext ctx, AdverseEventInput in, String key) {
        requireRole(ctx, WRITE_ROLES);
        requireKey(key);
        if (in == null) throw invalid("body is required");
        String facility = text(in.facilityId(), 64, "facilityId"), patientId = text(in.patientId(), 120, "patientId"), setId = text(in.catalogueId(), 120, "catalogueId"), code = text(in.termCode(), 40, "termCode");
        if (in.grade() == null || in.grade() < 1 || in.grade() > 5) throw invalid("grade must be 1 to 5");
        if (in.onsetDate() == null) throw invalid("onsetDate is required");
        String note = in.note() == null || in.note().isBlank() ? null : text(in.note(), 2000, "note");
        return tx.execute(ctx, () -> {
            String hash = IdempotencyKeys.sha256("onc-ae|" + in);
            var prior = idempotency.find(ctx.tenantId(), key);
            if (prior.isPresent()) {
                if (!prior.get().requestHash().equals(hash)) throw new SpecialtiesException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
                AdverseEvent replayed = repo.findAdverseEvent(ctx.tenantId(), prior.get().resultId()).orElseThrow(() -> new SpecialtiesException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key used by another resource"));
                requireFacility(ctx, replayed.facilityId());                                       // facility re-check on replay
                return replayed;
            }
            requireFacility(ctx, facility);
            requirePatient(ctx, patientId, facility);
            Instant now = now();
            if (in.onsetDate().isAfter(LocalDate.ofInstant(now, java.time.ZoneOffset.UTC).plusDays(1))) throw invalid("onsetDate cannot be in the future");
            RefSet set = repo.findReference(ctx.tenantId(), setId).filter(s -> s.kind().equals("ctcae_catalogue")).orElseThrow(() -> new SpecialtiesException(Kind.NOT_FOUND, "CTCAE catalogue not found"));
            Term term = repo.term(ctx.tenantId(), set.id(), code).orElseThrow(() -> new SpecialtiesException(Kind.NOT_FOUND, "term " + code + " is not in the imported catalogue"));
            if (!term.grades().contains(in.grade())) throw invalid("grade " + in.grade() + " is not defined for term " + code + " in CTCAE " + set.edition() + " (defined: " + term.grades() + ")");
            AdverseEvent e = new AdverseEvent(UUID.randomUUID().toString(), facility, patientId, set.id(), set.edition(), term.code(), term.name(), in.grade(), in.onsetDate(), note, ctx.actorId(), now);
            repo.insertAdverseEvent(ctx.tenantId(), e);
            audit.record(ctx, facility, "CREATE_ENCOUNTER", e.id(), "Recorded CTCAE adverse event " + e.id() + " (" + term.code() + " grade " + in.grade() + ")");
            events.publish(ctx, facility, e.id(), "oncology_adverse_event", "specialties.oncology.adverse_event_recorded", "{\"adverseEventId\":\"" + e.id() + "\",\"termCode\":\"" + term.code() + "\",\"grade\":" + in.grade() + "}");
            idempotency.remember(ctx.tenantId(), key, hash, e.id());
            return e;
        });
    }

    public AdverseEvent getAdverseEvent(TenantContext ctx, String id) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> {
            AdverseEvent e = repo.findAdverseEvent(ctx.tenantId(), id).orElseThrow(() -> new SpecialtiesException(Kind.NOT_FOUND, "adverse event not found"));
            requireFacility(ctx, e.facilityId());
            return e;
        });
    }

    public Page<AdverseEvent> listAdverseEvents(TenantContext ctx, String patientId, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        checkCursor(cursor);
        return tx.execute(ctx, () -> repo.pageAdverseEvents(ctx.tenantId(), blank(patientId), ctx.allowedFacilityIds(), cursor, Math.max(1, Math.min(limit, 200))));
    }

    // ---- helpers ------------------------------------------------------------------------------------------------------------------
    private void requirePatient(TenantContext ctx, String patientId, String facility) {
        var pt = patients.find(ctx, patientId).orElseThrow(() -> new SpecialtiesException(Kind.NOT_FOUND, "patient not found"));
        if (!pt.facilityId().equals(facility)) throw invalid("the patient belongs to another facility");
    }

    private static void requireFacility(TenantContext ctx, String facilityId) {
        if (!ctx.canAccessFacility(facilityId)) throw new SpecialtiesException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
    }

    private static void checkCursor(String cursor) {
        if (cursor != null && !cursor.isBlank() && !cursor.matches("[A-Za-z0-9_=-]{1,400}")) throw invalid("invalid cursor");
    }

    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    private static String blank(String v) { return v == null || v.isBlank() ? null : v.trim(); }

    private static void requireKey(String key) {
        if (key == null || key.isBlank()) throw invalid("Idempotency-Key header is required");
    }

    private static String text(String v, int max, String what) {
        if (v == null || v.isBlank()) throw invalid(what + " is required");
        if (v.length() > max) throw invalid(what + " too long (max " + max + ")");
        return v.trim();
    }

    private static SpecialtiesException invalid(String m) { return new SpecialtiesException(Kind.INVALID, m); }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new SpecialtiesException(Kind.FORBIDDEN, "role not permitted");
    }
}
