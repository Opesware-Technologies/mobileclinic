package com.opeshealth.public_health.application;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.public_health.application.StdException.Kind;
import com.opeshealth.public_health.application.StdRepository.*;
import com.opeshealth.public_health.domain.EpiStandard;
import com.opeshealth.public_health.domain.IdsrStandard;
import com.opeshealth.public_health.domain.MalariaStandard;
import com.opeshealth.public_health.domain.NcdStandard;
import com.opeshealth.public_health.domain.StdFields;
import com.opeshealth.public_health.domain.StdFields.Validated;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.time.temporal.IsoFields;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Service behind the published-standard registers: disease surveillance (WHO IDSR 3rd ed.), malaria register (WHO malaria guidelines), NCD register (WHO STEPS/PEN) and
 * immunisation (WHO EPI schedule + cold-chain log). The rules live in the domain classes, each citing its standard and version. Roles are the platform default pending the
 * owner's role catalogue (write admin|clinician, read admin|clinician|saas_admin, configuration admin) and are checked BEFORE the request body is looked at.
 */
public class StdService {
    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "saas_admin");
    public static final Set<String> WRITE_ROLES = Set.of("admin", "clinician");
    public static final Set<String> CONFIG_ROLES = Set.of("admin");
    public static final String SURVEILLANCE = "disease_surveillance", MALARIA = "malaria_register", NCD = "ncd_register", IMMUNISATION = "immunisation_cold_chain";
    public static final String CASE_REPORT = "case_report", MALARIA_CASE = "malaria_case", NCD_ENROLMENT = "ncd_enrolment", NCD_VISIT = "ncd_visit", VACCINATION = "vaccination", STOCK_LOG = "vaccine_stock_log";
    /** The tenant audit vocabulary is a closed, TypeScript-derived list (DB CHECK): the nearest existing actions are reused and the details name module, kind and record. */
    static final String AUDIT_RECORD = "SUBMIT_VERSIONED_FORM";
    static final String AUDIT_CONFIG = "ADD_TERMINOLOGY_CONCEPT";
    static final int SCAN_MAX = 20_000;

    private final TenantScopedTransactions tx;
    private final StdRepository repo;
    private final StdEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private AuditRecorder audit = AuditRecorder.NONE;
    private ImmunisationScheduleSource scheduleSource = ImmunisationScheduleSource.NONE;

    public StdService(TenantScopedTransactions tx, StdRepository repo, StdEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    public StdService withAudit(AuditRecorder audit) { this.audit = audit; return this; }

    /** The clinic-imported immunisation schedule (module 24 reference data); without it the immunisation register answers NOT_CONFIGURED, never a built-in schedule. */
    public StdService withImmunisationSchedule(ImmunisationScheduleSource source) { this.scheduleSource = java.util.Objects.requireNonNull(source); return this; }

    public interface StdEvents { void publish(TenantContext ctx, String facilityId, String aggregateId, String aggregateType, String eventType, String payloadJson); }

    public record Input(String facilityId, String subjectRef, String parentId, Map<String, Object> data) {}

    // ---- roles -----------------------------------------------------------------------------------------------------------------
    public void requireRead(TenantContext ctx) { requireRole(ctx, READ_ROLES); }
    public void requireWrite(TenantContext ctx) { requireRole(ctx, WRITE_ROLES); }
    public void requireConfig(TenantContext ctx) { requireRole(ctx, CONFIG_ROLES); }

    // ---- records ---------------------------------------------------------------------------------------------------------------
    public Rec create(TenantContext ctx, String module, String kind, Input in, String key) {
        requireRole(ctx, WRITE_ROLES);
        requireFacility(ctx, in.facilityId());
        return tx.execute(ctx, () -> {
            String material = module + "|" + kind + "|" + in;
            String replay = replay(ctx, key, material);
            if (replay != null) { Rec r = repo.find(ctx.tenantId(), module, kind, replay, false).orElseThrow(); if (!ctx.canAccessFacility(r.facilityId())) throw new StdException(Kind.NOT_FOUND, "record not found"); return r; }
            String parent = blank(in.parentId());
            Rec parentRec = null;
            if (NCD_VISIT.equals(kind)) {
                if (parent == null) throw new StdException(Kind.INVALID, "parentId (the enrolment) is required");
                parentRec = repo.find(ctx.tenantId(), NCD, NCD_ENROLMENT, parent, false).orElseThrow(() -> new StdException(Kind.NOT_FOUND, "enrolment not found"));
                if (!ctx.canAccessFacility(parentRec.facilityId())) throw new StdException(Kind.NOT_FOUND, "enrolment not found");
            } else if (parent != null) throw new StdException(Kind.INVALID, "parentId applies to NCD visits only");
            Validated v = validate(ctx, module, kind, in.data(), parentRec);
            Instant now = now();
            String facility = parentRec != null ? parentRec.facilityId() : blank(in.facilityId());
            String subject = parentRec != null ? parentRec.subjectRef() : blank(in.subjectRef());
            if (subject != null && subject.length() > 120) throw new StdException(Kind.INVALID, "subjectRef is too long");
            Rec r = new Rec(UUID.randomUUID().toString(), module, kind, facility, subject, parent, v.code(), v.eventDate(), IdsrStandard.isoYear(v.eventDate()), IdsrStandard.isoWeek(v.eventDate()),
                    v.classification(), v.status(), v.data(), ctx.actorId(), now, now, 1);
            repo.insert(ctx.tenantId(), r);
            events.publish(ctx, r.facilityId(), r.id(), "phs_" + kind, module + "." + kind + ".created", "{\"recordId\":\"" + r.id() + "\",\"kind\":\"" + kind + "\"}");
            audit.record(ctx, r.facilityId(), AUDIT_RECORD, r.id(), module + " " + kind + " record " + r.id());
            remember(ctx, key, material, r.id());
            return r;
        });
    }

    /** Merge-patch of the record's data (fields given replace, null removes), re-validated as a whole under the standard. */
    public Rec update(TenantContext ctx, String module, String kind, String id, Map<String, Object> patch, long expectedVersion) {
        requireRole(ctx, WRITE_ROLES);
        return tx.execute(ctx, () -> {
            Rec before = repo.find(ctx.tenantId(), module, kind, id, true).orElseThrow(() -> new StdException(Kind.NOT_FOUND, "record not found"));
            requireFacility(ctx, before.facilityId());
            if (before.version() != expectedVersion) throw new StdException(Kind.PRECONDITION_FAILED, "record changed; reload and retry");
            Map<String, Object> merged = new LinkedHashMap<>(before.data());
            merged.remove("definitionVersion");
            for (var e : (patch == null ? Map.<String, Object>of() : patch).entrySet()) { if (e.getValue() == null) merged.remove(e.getKey()); else merged.put(e.getKey(), e.getValue()); }
            Rec parentRec = before.parentId() == null ? null : repo.find(ctx.tenantId(), NCD, NCD_ENROLMENT, before.parentId(), false).orElseThrow();
            // derived fields are recomputed, never accepted from the client
            for (String derived : List.of("bpMeanSystolic", "bpMeanDiastolic", "bpCategory", "fastingGlucoseMmolL", "hba1cPercent", "glycaemicCategory", "hypertensionControl", "diabetesControl", "bmi", "bmiClass", "confirmed", "vvmDiscardRequired", "temperatureExcursion")) merged.remove(derived);
            restoreInputs(kind, before.data(), merged);
            Validated v = validate(ctx, module, kind, merged, parentRec);
            Rec after = new Rec(id, module, kind, before.facilityId(), before.subjectRef(), before.parentId(), v.code(), v.eventDate(), IdsrStandard.isoYear(v.eventDate()), IdsrStandard.isoWeek(v.eventDate()),
                    v.classification(), v.status(), v.data(), before.createdBy(), before.createdAt(), now(), before.version() + 1);
            if (!repo.save(ctx.tenantId(), before, after)) throw new StdException(Kind.PRECONDITION_FAILED, "record changed concurrently");
            events.publish(ctx, after.facilityId(), id, "phs_" + kind, module + "." + kind + ".updated", "{\"recordId\":\"" + id + "\",\"kind\":\"" + kind + "\"}");
            audit.record(ctx, after.facilityId(), AUDIT_RECORD, id, module + " " + kind + " record " + id + " v" + after.version());
            return after;
        });
    }

    /** Derived values are recomputed, so inputs that were stored only in derived form (glucose, HbA1c, BP readings) are carried over from the stored record unless the patch replaces them. */
    private static void restoreInputs(String kind, Map<String, Object> stored, Map<String, Object> merged) {
        if (NCD_VISIT.equals(kind)) {
            if (!merged.containsKey("fastingGlucose") && stored.get("fastingGlucoseMmolL") != null) merged.put("fastingGlucose", Map.of("value", stored.get("fastingGlucoseMmolL"), "unit", "mmol/L"));
            if (!merged.containsKey("hba1c") && stored.get("hba1cPercent") != null) merged.put("hba1c", Map.of("value", stored.get("hba1cPercent"), "unit", "%"));
        }
    }

    public Rec get(TenantContext ctx, String module, String kind, String id) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> {
            Rec r = repo.find(ctx.tenantId(), module, kind, id, false).orElseThrow(() -> new StdException(Kind.NOT_FOUND, "record not found"));
            if (!ctx.canAccessFacility(r.facilityId())) throw new StdException(Kind.NOT_FOUND, "record not found");
            return r;
        });
    }

    public Page<Rec> list(TenantContext ctx, String module, String kind, Filter f, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.list(ctx.tenantId(), module, kind, f, ctx.allowedFacilityIds(), cursor, Math.max(1, Math.min(limit, 200))));
    }

    private Validated validate(TenantContext ctx, String module, String kind, Map<String, Object> data, Rec parent) {
        try {
            if (data == null) throw new StdFields.Invalid("data is required");
            if (data.size() > 100) throw new StdFields.Invalid("data has too many entries");
            return switch (module + "/" + kind) {
                case SURVEILLANCE + "/" + CASE_REPORT -> IdsrStandard.validateCase(data);
                case MALARIA + "/" + MALARIA_CASE -> MalariaStandard.validate(data);
                case NCD + "/" + NCD_ENROLMENT -> NcdStandard.validateEnrolment(data);
                case NCD + "/" + NCD_VISIT -> NcdStandard.validateVisit(data, parent.data().get("condition").toString(), LocalDate.parse(parent.data().get("enrolmentDate").toString()), String.valueOf(parent.data().getOrDefault("glycaemicScheme", "WHO"))).validated();
                case IMMUNISATION + "/" + VACCINATION -> { var sch = requireSchedule(ctx); yield EpiStandard.validateVaccination(data, vaccineCodes(sch), sch.version()); }
                case IMMUNISATION + "/" + STOCK_LOG -> { var sch = requireSchedule(ctx); yield EpiStandard.validateStockLog(data, vaccineCodes(sch), sch.version()); }
                default -> throw new StdException(Kind.INVALID, "unknown record kind");
            };
        } catch (StdFields.Invalid e) { throw new StdException(Kind.INVALID, e.getMessage()); }
    }

    // ---- configuration (versioned catalogue overrides) -----------------------------------------------------------------------------
    public record Effective(Map<String, Object> value, long version, boolean overridden) {}

    public Effective config(TenantContext ctx, String module, String key, Map<String, Object> defaults) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.config(ctx.tenantId(), module, key).map(c -> new Effective(c.value(), c.version(), true)).orElse(new Effective(defaults, 0, false)));
    }

    /** Admin only; the value is validated by the standard's own rules before it is stored; If-Match 0 creates, n updates version n. */
    public Effective putConfig(TenantContext ctx, String module, String key, Map<String, Object> value, long ifMatch) {
        requireRole(ctx, CONFIG_ROLES);
        return tx.execute(ctx, () -> {
            try { validateConfig(module, key, value); } catch (StdFields.Invalid e) { throw new StdException(Kind.INVALID, e.getMessage()); }
            if (!repo.putConfig(ctx.tenantId(), module, key, value, ifMatch, ctx.actorId(), now())) throw new StdException(Kind.PRECONDITION_FAILED, "configuration changed; reload and retry (If-Match 0 creates)");
            events.publish(ctx, null, module + ":" + key, "phs_config", module + ".config.updated", "{\"key\":\"" + key + "\"}");
            audit.record(ctx, null, AUDIT_CONFIG, module + ":" + key, module + " configuration " + key + " v" + (ifMatch + 1));
            return new Effective(value, ifMatch + 1, true);
        });
    }

    @SuppressWarnings("unchecked")
    static void validateConfig(String module, String key, Map<String, Object> value) {
        if (value == null) throw new StdFields.Invalid("value is required");
        if (key.startsWith("idsr_threshold:")) {
            String code = key.substring("idsr_threshold:".length());
            var d = IdsrStandard.disease(code).orElseThrow(() -> new StdFields.Invalid("unknown disease code"));
            IdsrStandard.thresholdFrom(value, d.defaultThreshold());
        } else if (key.equals("ncd_settings")) {
            StdFields.oneOf(value, "glycaemicScheme", NcdStandard.SCHEMES, true);
        } else throw new StdFields.Invalid("unknown configuration key");
    }

    // ---- surveillance reports -------------------------------------------------------------------------------------------------------
    public List<IdsrStandard.WeeklyRow> weekly(TenantContext ctx, int isoYear, int isoWeek) {
        requireRole(ctx, READ_ROLES);
        checkWeek(isoYear, isoWeek);
        return tx.execute(ctx, () -> {
            List<Rec> rs = repo.scan(ctx.tenantId(), SURVEILLANCE, CASE_REPORT, new Filter(null, null, null, null, null, null, null, isoYear, isoWeek), ctx.allowedFacilityIds(), SCAN_MAX);
            return IdsrStandard.weekly(rs.stream().map(r -> new IdsrStandard.CaseLine(r.code(), r.classification(), ((Number) r.data().get("ageYears")).intValue(), r.status())).toList());
        });
    }

    public IdsrStandard.Threshold effectiveThreshold(TenantContext ctx, IdsrStandard.Disease d) {
        return repo.config(ctx.tenantId(), SURVEILLANCE, "idsr_threshold:" + d.code()).map(c -> IdsrStandard.thresholdFrom(c.value(), d.defaultThreshold())).orElse(d.defaultThreshold());
    }

    public List<IdsrStandard.Threshold> thresholdsInEffect(TenantContext ctx) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> IdsrStandard.CATALOGUE.stream().map(d -> effectiveThreshold(ctx, d)).toList());
    }

    public List<IdsrStandard.Evaluation> alerts(TenantContext ctx, int isoYear, int isoWeek) {
        requireRole(ctx, READ_ROLES);
        checkWeek(isoYear, isoWeek);
        return tx.execute(ctx, () -> {
            List<IdsrStandard.Evaluation> out = new ArrayList<>();
            Set<String> scope = ctx.allowedFacilityIds();
            LocalDate monday = mondayOf(isoYear, isoWeek);
            for (var d : IdsrStandard.CATALOGUE) {
                var t = effectiveThreshold(ctx, d);
                long window = repo.count(ctx.tenantId(), SURVEILLANCE, CASE_REPORT, d.code(), monday.minusWeeks(t.windowWeeks() - 1L), monday.plusDays(6), scope);
                long week = t.windowWeeks() == 1 ? window : repo.count(ctx.tenantId(), SURVEILLANCE, CASE_REPORT, d.code(), monday, monday.plusDays(6), scope);
                List<Long> history = null;
                if ("HISTORICAL".equals(t.method())) {
                    history = new ArrayList<>();
                    for (int y = isoYear - 1; y >= isoYear - t.historyYears(); y--) {
                        if (isoWeek == 53 && LocalDate.of(y, 12, 28).get(IsoFields.WEEK_OF_WEEK_BASED_YEAR) < 53) continue;
                        LocalDate m = mondayOf(y, isoWeek);
                        history.add(repo.count(ctx.tenantId(), SURVEILLANCE, CASE_REPORT, d.code(), m.minusWeeks(t.windowWeeks() - 1L), m.plusDays(6), scope));
                    }
                }
                out.add(IdsrStandard.evaluate(d.code(), isoYear, isoWeek, t, window, week, history));
            }
            return out;
        });
    }

    // ---- malaria / NCD reports ----------------------------------------------------------------------------------------------------------
    public MalariaStandard.Summary monthly(TenantContext ctx, YearMonth month) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> {
            List<Rec> rs = repo.scan(ctx.tenantId(), MALARIA, MALARIA_CASE, new Filter(null, null, null, null, null, month.atDay(1), month.atEndOfMonth(), null, null), ctx.allowedFacilityIds(), SCAN_MAX);
            return MalariaStandard.summarise(month, rs.stream().map(r -> new MalariaStandard.Line(r.classification(), (String) r.data().get("species"), (String) r.data().get("testMethod"), (String) r.data().get("testResult"),
                    ((Number) r.data().get("ageYears")).intValue(), (String) r.data().get("origin"), (String) r.data().get("pregnancy"), (String) r.data().get("outcome"))).toList());
        });
    }

    public NcdStandard.ControlSummary controlStatus(TenantContext ctx, LocalDate asOf, String condition) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> {
            Set<String> scope = ctx.allowedFacilityIds();
            List<Rec> enrol = repo.scan(ctx.tenantId(), NCD, NCD_ENROLMENT, new Filter(condition, null, null, null, null, null, asOf, null, null), scope, SCAN_MAX);
            Set<String> ids = enrol.stream().map(Rec::id).collect(Collectors.toSet());
            List<Rec> visits = repo.scan(ctx.tenantId(), NCD, NCD_VISIT, new Filter(condition, null, null, null, null, null, asOf, null, null), scope, SCAN_MAX);
            return NcdStandard.summarise(asOf, enrol.stream().map(r -> new String[] {r.id()}).toList(), visits.stream().filter(v -> ids.contains(v.parentId())).map(v -> new NcdStandard.VisitLine(v.parentId(), v.code(), v.eventDate(), v.status(),
                    (String) v.data().get("hypertensionControl"), (String) v.data().get("diabetesControl"), v.data().get("nextVisitDate") == null ? null : LocalDate.parse(v.data().get("nextVisitDate").toString()))).toList());
        });
    }

    // ---- immunisation ----------------------------------------------------------------------------------------------------------------------
    /** The clinic's imported schedule, read-only here: it is imported (and replaced) through module 24's reference-data import, the only copy. */
    public ImmunisationScheduleSource.Schedule schedule(TenantContext ctx) {
        requireRole(ctx, READ_ROLES);
        return requireSchedule(ctx);
    }

    private ImmunisationScheduleSource.Schedule requireSchedule(TenantContext ctx) {
        return scheduleSource.active(ctx).orElseThrow(StdService::noSchedule);
    }

    private static StdException noSchedule() {
        return new StdException(Kind.NOT_CONFIGURED, "no immunisation schedule has been imported for this clinic (module 24 reference data); none is built in");
    }

    private static Set<String> vaccineCodes(ImmunisationScheduleSource.Schedule s) {
        return s.doses().stream().map(ImmunisationScheduleSource.Dose::vaccine).collect(Collectors.toCollection(java.util.LinkedHashSet::new));
    }

    /** Due/overdue for one child against the imported schedule. Doses come from the request and, when subjectRef is given, from the vaccination register (earliest date wins on a duplicate dose). */
    public List<ImmunisationScheduleSource.DueItem> due(TenantContext ctx, LocalDate dob, LocalDate asOf, String subjectRef, List<ImmunisationScheduleSource.Given> given) {
        requireRole(ctx, READ_ROLES);
        if (asOf.isBefore(dob)) throw new StdException(Kind.INVALID, "asOf cannot be before the date of birth");
        if (given.size() > 500) throw new StdException(Kind.INVALID, "too many given doses (max 500)");
        for (var g : given) if (g.date().isBefore(dob) || g.date().isAfter(asOf)) throw new StdException(Kind.INVALID, "a vaccination date must be between the date of birth and asOf");
        return tx.execute(ctx, () -> {
            List<ImmunisationScheduleSource.Given> all = new ArrayList<>(given);
            if (subjectRef != null) {
                for (Rec r : repo.scan(ctx.tenantId(), IMMUNISATION, VACCINATION, new Filter(null, null, null, null, subjectRef, null, null, null, null), ctx.allowedFacilityIds(), 500))
                    if (!r.eventDate().isBefore(dob) && !r.eventDate().isAfter(asOf)) all.add(new ImmunisationScheduleSource.Given(r.code(), ((Number) r.data().get("dose")).intValue(), r.eventDate()));
            }
            return scheduleSource.assess(ctx, dob, asOf, all).orElseThrow(StdService::noSchedule);
        });
    }

    public List<Balance> stockBalance(TenantContext ctx) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.stockBalance(ctx.tenantId(), ctx.allowedFacilityIds()));
    }

    // ---- helpers ----------------------------------------------------------------------------------------------------------------------------
    public static LocalDate mondayOf(int isoYear, int isoWeek) {
        return LocalDate.of(isoYear, 1, 4).with(IsoFields.WEEK_OF_WEEK_BASED_YEAR, isoWeek).with(DayOfWeek.MONDAY);
    }

    private static void checkWeek(int isoYear, int isoWeek) {
        if (isoYear < 1990 || isoYear > 2200) throw new StdException(Kind.INVALID, "isoYear is out of range");
        int max = LocalDate.of(isoYear, 12, 28).get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
        if (isoWeek < 1 || isoWeek > max) throw new StdException(Kind.INVALID, "isoWeek must be 1-" + max + " for " + isoYear);
    }

    private String replay(TenantContext ctx, String key, String material) {
        if (key == null || idempotency == null) return null;
        var prior = idempotency.find(ctx.tenantId(), key);
        if (prior.isEmpty()) return null;
        if (!prior.get().requestHash().equals(IdempotencyKeys.sha256(material))) throw new StdException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
        return prior.get().resultId();
    }

    private void remember(TenantContext ctx, String key, String material, String resultId) {
        if (key != null && idempotency != null) idempotency.remember(ctx.tenantId(), key, IdempotencyKeys.sha256(material), resultId);
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    private static void requireFacility(TenantContext ctx, String facilityId) {
        if (facilityId != null && !facilityId.isBlank() && !ctx.canAccessFacility(facilityId)) throw new StdException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
    }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new StdException(Kind.FORBIDDEN, "role not permitted");
    }
}
