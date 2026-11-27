package com.opeshealth.inpatient_acute.application.paediatrics;

import com.opeshealth.inpatient_acute.application.InpatientException;
import com.opeshealth.inpatient_acute.application.InpatientException.Kind;
import com.opeshealth.inpatient_acute.application.paediatrics.PaediatricReferenceRepository.RefSet;
import com.opeshealth.inpatient_acute.domain.paediatrics.EpiSchedule;
import com.opeshealth.inpatient_acute.domain.paediatrics.Lms;
import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * Module 24 paediatrics: WHO child growth z-scores (LMS method) and the immunisation schedule due/overdue logic, both over reference tables the CLINIC imported (flag {@code api.neonatal}).
 * Nothing numeric is shipped; with no import the calculations answer 422 NOT_CONFIGURED. Role is checked before the body. Calculations store nothing and name no patient.
 * Imports are tenant-wide admin settings: versioned (insert-only, the earlier set stays inactive), idempotent, audited with ids and counts only.
 */
public class PaediatricsService {
    public static final Set<String> IMPORT_ROLES = Set.of("admin");
    public static final Set<String> READ_ROLES = Set.of("admin", "clinician");
    public static final Set<String> CALC_ROLES = Set.of("admin", "clinician", "triage_nurse", "ward_nurse");
    public static final Set<String> INDICATORS = Set.of("weight_for_age", "length_for_age", "height_for_age", "bmi_for_age", "head_circumference_for_age");
    /** Months are derived from days at the mean Gregorian month (365.25 / 12); only used when the imported table is in months. */
    static final double DAYS_PER_MONTH = 365.25 / 12;

    public record GrowthRow(Double age, Double l, Double m, Double s) {}
    public record GrowthImport(String indicator, String sex, String ageUnit, Boolean tailAdjustment, String source, String version, List<GrowthRow> rows) {}
    public record DoseIn(String vaccineCode, Integer doseNumber, String label, Integer minAgeDays, Integer dueAgeDays, Integer overdueAfterDays, Integer minIntervalDays) {}
    public record ScheduleImport(String source, String version, List<DoseIn> doses) {}
    public record ZInput(String indicator, String sex, LocalDate dateOfBirth, LocalDate measuredOn, Double value) {}
    public record ZResult(String indicator, String sex, long ageDays, double age, String ageUnit, double zScore, boolean interpolated, boolean tailAdjusted, String referenceSetId, String source, String versionLabel) {}
    public record GivenIn(String vaccineCode, Integer doseNumber, LocalDate givenOn) {}
    public record AssessInput(LocalDate dateOfBirth, LocalDate asOf, List<GivenIn> given) {}
    public record AssessResult(String scheduleId, String source, String versionLabel, long ageDays, List<EpiSchedule.Result> doses) {}

    private final TenantScopedTransactions tx;
    private final PaediatricReferenceRepository repo;
    private final IdempotencyKeys idempotency;
    private final Clock clock;
    private final ObjectMapper json = JsonMapper.builder().build();
    private AuditRecorder audit = AuditRecorder.NONE;

    public PaediatricsService(TenantScopedTransactions tx, PaediatricReferenceRepository repo, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.idempotency = idempotency; this.clock = clock;
    }

    public PaediatricsService withAudit(AuditRecorder audit) { this.audit = Objects.requireNonNull(audit, "audit"); return this; }

    public void authorizeCalc(TenantContext ctx) { requireRole(ctx, CALC_ROLES); }

    // ---- imports ------------------------------------------------------------------------------------------------------------------
    public RefSet importGrowth(TenantContext ctx, GrowthImport in, String key) {
        requireRole(ctx, IMPORT_ROLES);
        requireKey(key);
        if (in == null) throw invalid("body is required");
        if (in.indicator() == null || !INDICATORS.contains(in.indicator())) throw invalid("indicator must be one of " + new java.util.TreeSet<>(INDICATORS));
        if (!"female".equals(in.sex()) && !"male".equals(in.sex())) throw invalid("sex must be female or male");
        if (!"days".equals(in.ageUnit()) && !"months".equals(in.ageUnit())) throw invalid("ageUnit must be days or months");
        String source = text(in.source(), 300, "source"), version = text(in.version(), 60, "version");
        if (in.rows() == null) throw invalid("rows are required");
        List<Lms.Row> rows = new ArrayList<>();
        for (GrowthRow r : in.rows()) {
            if (r == null || r.age() == null || r.l() == null || r.m() == null || r.s() == null) throw invalid("every row needs age, l, m and s");
            rows.add(new Lms.Row(r.age(), r.l(), r.m(), r.s()));
        }
        String problem = Lms.validate(rows);
        if (problem != null) throw invalid(problem);
        var arr = json.createArrayNode();
        for (Lms.Row r : rows) arr.addArray().add(r.x()).add(r.l()).add(r.m()).add(r.s());
        String payload = arr.toString();
        String hash = IdempotencyKeys.sha256("paed-growth|" + in.indicator() + "|" + in.sex() + "|" + in.ageUnit() + "|" + in.tailAdjustment() + "|" + source + "|" + version + "|" + payload);
        return tx.execute(ctx, () -> {
            var prior = idempotency.find(ctx.tenantId(), key);
            if (prior.isPresent()) return replay(ctx, prior.get(), hash);
            Instant now = now();
            RefSet s = new RefSet(UUID.randomUUID().toString(), "growth_lms", in.indicator(), in.sex(), in.ageUnit(), Boolean.TRUE.equals(in.tailAdjustment()), source, version, rows.size(), true, ctx.actorId(), now, payload);
            repo.deactivateOthers(ctx.tenantId(), s.kind(), s.indicator(), s.sex());
            repo.insert(ctx.tenantId(), s);
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", s.id(), "Imported paediatric growth reference " + in.indicator() + "/" + in.sex() + " (" + rows.size() + " rows)");
            idempotency.remember(ctx.tenantId(), key, hash, s.id());
            return s;
        });
    }

    public RefSet importSchedule(TenantContext ctx, ScheduleImport in, String key) {
        requireRole(ctx, IMPORT_ROLES);
        requireKey(key);
        if (in == null) throw invalid("body is required");
        String source = text(in.source(), 300, "source"), version = text(in.version(), 60, "version");
        if (in.doses() == null) throw invalid("doses are required");
        List<EpiSchedule.Dose> doses = new ArrayList<>();
        for (DoseIn d : in.doses()) {
            if (d == null || d.doseNumber() == null || d.minAgeDays() == null || d.dueAgeDays() == null) throw invalid("every dose needs vaccineCode, doseNumber, label, minAgeDays and dueAgeDays");
            doses.add(new EpiSchedule.Dose(d.vaccineCode(), d.doseNumber(), d.label(), d.minAgeDays(), d.dueAgeDays(), d.overdueAfterDays(), d.minIntervalDays()));
        }
        String problem = EpiSchedule.validate(doses);
        if (problem != null) throw invalid(problem);
        var arr = json.createArrayNode();
        for (EpiSchedule.Dose d : doses) {
            var o = arr.addObject();
            o.put("vaccineCode", d.vaccineCode()).put("doseNumber", d.doseNumber()).put("label", d.label()).put("minAgeDays", d.minAgeDays()).put("dueAgeDays", d.dueAgeDays());
            if (d.overdueAfterDays() != null) o.put("overdueAfterDays", d.overdueAfterDays());
            if (d.minIntervalDays() != null) o.put("minIntervalDays", d.minIntervalDays());
        }
        String payload = arr.toString();
        String hash = IdempotencyKeys.sha256("paed-epi|" + source + "|" + version + "|" + payload);
        return tx.execute(ctx, () -> {
            var prior = idempotency.find(ctx.tenantId(), key);
            if (prior.isPresent()) return replay(ctx, prior.get(), hash);
            Instant now = now();
            RefSet s = new RefSet(UUID.randomUUID().toString(), "epi_schedule", null, null, null, false, source, version, doses.size(), true, ctx.actorId(), now, payload);
            repo.deactivateOthers(ctx.tenantId(), s.kind(), null, null);
            repo.insert(ctx.tenantId(), s);
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", s.id(), "Imported immunisation schedule (" + doses.size() + " doses)");
            idempotency.remember(ctx.tenantId(), key, hash, s.id());
            return s;
        });
    }

    private RefSet replay(TenantContext ctx, IdempotencyKeys.Prior prior, String hash) {
        if (!prior.requestHash().equals(hash)) throw new InpatientException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
        return repo.findSet(ctx.tenantId(), prior.resultId()).orElseThrow(() -> new InpatientException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key used by another resource"));
    }

    public List<RefSet> list(TenantContext ctx, String kind) {
        requireRole(ctx, READ_ROLES);
        if (kind != null && !kind.equals("growth_lms") && !kind.equals("epi_schedule")) throw invalid("kind must be growth_lms or epi_schedule");
        return tx.execute(ctx, () -> repo.list(ctx.tenantId(), kind, 200));
    }

    // ---- calculations -------------------------------------------------------------------------------------------------------------
    public ZResult zScore(TenantContext ctx, ZInput in) {
        requireRole(ctx, CALC_ROLES);
        if (in == null) throw invalid("body is required");
        if (in.indicator() == null || !INDICATORS.contains(in.indicator())) throw invalid("indicator must be one of " + new java.util.TreeSet<>(INDICATORS));
        if (!"female".equals(in.sex()) && !"male".equals(in.sex())) throw invalid("sex must be female or male");
        if (in.dateOfBirth() == null || in.measuredOn() == null) throw invalid("dateOfBirth and measuredOn are required");
        if (in.measuredOn().isBefore(in.dateOfBirth())) throw invalid("measuredOn is before the date of birth");
        if (in.value() == null || !(in.value() > 0) || !Double.isFinite(in.value())) throw invalid("value must be a positive number");
        long days = ChronoUnit.DAYS.between(in.dateOfBirth(), in.measuredOn());
        return tx.execute(ctx, () -> {
            RefSet set = repo.active(ctx.tenantId(), "growth_lms", in.indicator(), in.sex())
                    .orElseThrow(() -> new InpatientException(Kind.NOT_CONFIGURED, "no growth reference has been imported for " + in.indicator() + " / " + in.sex()));
            double age = "months".equals(set.ageUnit()) ? days / DAYS_PER_MONTH : days;
            List<Lms.Row> rows = new ArrayList<>();
            for (JsonNode n : json.readTree(set.payload())) rows.add(new Lms.Row(n.get(0).asDouble(), n.get(1).asDouble(), n.get(2).asDouble(), n.get(3).asDouble()));
            Lms.Point p;
            try {
                p = Lms.at(rows, age);
            } catch (Lms.OutOfRange e) {
                throw new InpatientException(Kind.NOT_CONFIGURED, e.getMessage() + " (" + set.ageUnit() + ")");
            }
            double z = Lms.z(p, in.value(), set.tailAdjustment());
            return new ZResult(in.indicator(), in.sex(), days, age, set.ageUnit(), z, p.interpolated(), set.tailAdjustment() && Math.abs(Lms.z(p, in.value(), false)) > 3, set.id(), set.source(), set.versionLabel());
        });
    }

    public AssessResult assess(TenantContext ctx, AssessInput in) {
        requireRole(ctx, CALC_ROLES);
        if (in == null) throw invalid("body is required");
        if (in.dateOfBirth() == null || in.asOf() == null) throw invalid("dateOfBirth and asOf are required");
        if (in.asOf().isBefore(in.dateOfBirth())) throw invalid("asOf is before the date of birth");
        List<EpiSchedule.Given> given = new ArrayList<>();
        if (in.given() != null) {
            if (in.given().size() > 500) throw invalid("too many given doses (max 500)");
            for (GivenIn g : in.given()) {
                if (g == null || g.vaccineCode() == null || g.doseNumber() == null || g.givenOn() == null) throw invalid("every given dose needs vaccineCode, doseNumber and givenOn");
                if (g.givenOn().isBefore(in.dateOfBirth()) || g.givenOn().isAfter(in.asOf())) throw invalid("givenOn must fall between the date of birth and asOf");
                given.add(new EpiSchedule.Given(g.vaccineCode(), g.doseNumber(), g.givenOn()));
            }
        }
        return tx.execute(ctx, () -> {
            RefSet set = repo.active(ctx.tenantId(), "epi_schedule", null, null).orElseThrow(() -> new InpatientException(Kind.NOT_CONFIGURED, "no immunisation schedule has been imported"));
            return new AssessResult(set.id(), set.source(), set.versionLabel(), ChronoUnit.DAYS.between(in.dateOfBirth(), in.asOf()), EpiSchedule.assess(doses(set), in.dateOfBirth(), in.asOf(), given));
        });
    }

    private List<EpiSchedule.Dose> doses(RefSet set) {
        List<EpiSchedule.Dose> doses = new ArrayList<>();
        for (JsonNode n : json.readTree(set.payload()))
            doses.add(new EpiSchedule.Dose(n.get("vaccineCode").asString(), n.get("doseNumber").asInt(), n.get("label").asString(), n.get("minAgeDays").asInt(), n.get("dueAgeDays").asInt(),
                    n.has("overdueAfterDays") ? n.get("overdueAfterDays").asInt() : null, n.has("minIntervalDays") ? n.get("minIntervalDays").asInt() : null));
        return doses;
    }

    // ---- cross-module read API (application types only) ----------------------------------------------------------------------------
    // Other modules (public_health immunisation register, module 43) read the clinic's ONE imported immunisation schedule through these methods, so no second copy of
    // the schedule exists. They carry no role check of their own: the calling module has already authorised the request against its own roles and flag.
    public record ScheduleDose(String vaccineCode, int doseNumber, String label, int minAgeDays, int dueAgeDays, Integer overdueAfterDays, Integer minIntervalDays) {}
    public record ActiveSchedule(String id, String source, String versionLabel, List<ScheduleDose> doses) {}
    public record DoseStatus(String vaccineCode, int doseNumber, String label, String status, LocalDate dueOn, LocalDate overdueFrom, LocalDate givenOn) {}

    /** The active clinic-imported immunisation schedule, or empty when none has been imported (never defaulted). */
    public java.util.Optional<ActiveSchedule> activeImmunisationSchedule(TenantContext ctx) {
        return tx.execute(ctx, () -> repo.active(ctx.tenantId(), "epi_schedule", null, null).map(set -> new ActiveSchedule(set.id(), set.source(), set.versionLabel(),
                doses(set).stream().map(d -> new ScheduleDose(d.vaccineCode(), d.doseNumber(), d.label(), d.minAgeDays(), d.dueAgeDays(), d.overdueAfterDays(), d.minIntervalDays())).toList())));
    }

    /** Due / overdue per dose of the active imported schedule (same arithmetic as {@link #assess}); empty when no schedule has been imported. */
    public java.util.Optional<List<DoseStatus>> assessAgainstActiveSchedule(TenantContext ctx, LocalDate dateOfBirth, LocalDate asOf, List<GivenIn> given) {
        if (dateOfBirth == null || asOf == null) throw invalid("dateOfBirth and asOf are required");
        if (asOf.isBefore(dateOfBirth)) throw invalid("asOf is before the date of birth");
        List<EpiSchedule.Given> gs = new ArrayList<>();
        for (GivenIn g : given) gs.add(new EpiSchedule.Given(g.vaccineCode(), g.doseNumber(), g.givenOn()));
        return tx.execute(ctx, () -> repo.active(ctx.tenantId(), "epi_schedule", null, null).map(set -> EpiSchedule.assess(doses(set), dateOfBirth, asOf, gs).stream()
                .map(r -> new DoseStatus(r.dose().vaccineCode(), r.dose().doseNumber(), r.dose().label(), r.status().name(), r.dueOn(), r.overdueFrom(), r.givenOn())).toList()));
    }

    // ---- helpers ------------------------------------------------------------------------------------------------------------------
    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    private static void requireKey(String key) {
        if (key == null || key.isBlank()) throw invalid("Idempotency-Key header is required");
    }

    private static String text(String v, int max, String what) {
        if (v == null || v.isBlank()) throw invalid(what + " is required");
        if (v.length() > max) throw invalid(what + " too long (max " + max + ")");
        return v.trim();
    }

    private static InpatientException invalid(String m) { return new InpatientException(Kind.INVALID, m); }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new InpatientException(Kind.FORBIDDEN, "role not permitted");
    }
}
