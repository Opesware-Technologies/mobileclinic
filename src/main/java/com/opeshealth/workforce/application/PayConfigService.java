package com.opeshealth.workforce.application;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.workforce.application.PayConfigRepository.EmployeeRef;
import com.opeshealth.workforce.application.PayConfigRepository.Row;
import com.opeshealth.workforce.application.WorkforceException.Kind;
import com.opeshealth.workforce.domain.PayConfig.*;
import static com.opeshealth.workforce.domain.PayConfig.grade;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Clinic salary configuration (D830-D839): the clinic's own grades and amounts, each employee's pay components, the pay-period settings, the readiness check and the CSV tools.
 * Nothing is seeded or defaulted. Pay history is insert-only and versioned (current = latest effective on or before a date); every change is audited (ids, versions and counts only,
 * never amounts). Writes: clinic admin and the hr_payroll login role. The role is checked before anything about the request is read. An employee may read only their OWN record.
 */
public class PayConfigService {
    public static final Set<String> WRITE_ROLES = Set.of("admin", "hr_payroll");
    public static final Set<String> READ_ROLES = WRITE_ROLES;
    /** Every staff login role: the employee reads their OWN record through {@link #me}; the link between login and employee decides which one. */
    public static final Set<String> SELF_ROLES = Set.of("admin", "hr_payroll", "clinician", "triage_nurse", "pharmacist", "cashier", "lab_technician", "radiographer");
    public static final int MAX_ROWS = 2000;
    public static final int MAX_REJECTS = 100;
    public static final String EXPORT_HEADER = "employeeNumber,fullName,effectiveFrom,gradeCode,baseSalaryXaf,onCallAllowanceXaf,clinicalRiskAllowanceXaf,transportHousingAllowanceXaf,otherAllowancesXaf,bonusXaf,fixedDeductionsXaf,overtimeRatePerHourXaf,note";

    public record ConfigInput(LocalDate effectiveFrom, Components components, String note, Long expectedVersion) {}
    public record ScaleInput(String label, LocalDate effectiveFrom, long baseSalaryXaf, Long expectedVersion) {}
    public record SettingsInput(Integer payDayOfMonth, String defaultPaymentMethod, Long expectedVersion) {}
    public record Upserted<T>(T value, boolean created) {}
    public record EmployeePay(EmployeeRef employee, LocalDate asOf, Row current, List<Config> history) {}
    public record Reject(int row, String reason) {}
    public record ImportResult(boolean dryRun, int created, int unchanged, int skipped, int rejected, List<Reject> rejects, boolean rejectsTruncated) {}
    public record Gap(String employeeId, String employeeNumber, String fullName, String reason) {}
    public record Readiness(boolean ready, LocalDate asOf, int employees, int configured, int unconfigured, List<Gap> gaps, boolean gapsTruncated, int gradesDefined, boolean periodSettingsConfigured) {}

    private final TenantScopedTransactions tx;
    private final PayConfigRepository repo;
    private final Clock clock;
    private AuditRecorder audit = AuditRecorder.NONE;

    public PayConfigService(TenantScopedTransactions tx, PayConfigRepository repo, Clock clock) { this.tx = tx; this.repo = repo; this.clock = clock; }

    public PayConfigService withAudit(AuditRecorder audit) { this.audit = Objects.requireNonNull(audit); return this; }

    // ---- role gates (called by the controller BEFORE the body is read) ------------------------------------------------------------------
    public void requireWrite(TenantContext ctx) { requireRole(ctx, WRITE_ROLES); }
    public void requireRead(TenantContext ctx) { requireRole(ctx, READ_ROLES); }
    public void requireSelf(TenantContext ctx) { requireRole(ctx, SELF_ROLES); }

    // ---- scales -------------------------------------------------------------------------------------------------------------------------
    public List<Scale> scales(TenantContext ctx, LocalDate asOf, boolean history) {
        requireRead(ctx);
        return tx.execute(ctx, () -> repo.scales(ctx.tenantId(), asOf == null ? today() : asOf, history));
    }

    public Upserted<Scale> upsertScale(TenantContext ctx, String gradeCode, ScaleInput in) {
        requireWrite(ctx);
        String grade = valid(() -> grade(gradeCode));
        if (grade == null) throw new WorkforceException(Kind.INVALID, "gradeCode is required");
        if (in == null || in.effectiveFrom() == null) throw new WorkforceException(Kind.INVALID, "effectiveFrom is required");
        String label = blank(in.label());
        if (label != null && label.length() > 120) throw new WorkforceException(Kind.INVALID, "label is at most 120 characters");
        return tx.execute(ctx, () -> {
            Optional<Scale> latest = repo.latestScale(ctx.tenantId(), grade);
            long currentNo = latest.map(Scale::versionNo).orElse(0);
            if (in.expectedVersion() != null && in.expectedVersion() != currentNo) throw new WorkforceException(Kind.VERSION_CONFLICT, "grade " + grade + " changed concurrently (current version " + currentNo + ")");
            Scale s = valid(() -> new Scale(UUID.randomUUID().toString(), grade, label, in.effectiveFrom(), in.baseSalaryXaf(), (int) currentNo + 1, now(), ctx.actorId()));
            Optional<Scale> same = repo.scales(ctx.tenantId(), null, true).stream().filter(x -> x.gradeCode().equals(grade) && x.effectiveFrom().equals(in.effectiveFrom())).findFirst();
            if (same.isPresent() && same.get().baseSalaryXaf() == s.baseSalaryXaf() && Objects.equals(same.get().label(), label)) return new Upserted<>(same.get(), false);
            insertUnique(() -> repo.insertScale(ctx.tenantId(), s), "grade " + grade);
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", "pay-scale:" + grade, "Pay scale " + grade + " version " + s.versionNo() + " effective " + s.effectiveFrom());
            return new Upserted<>(s, true);
        });
    }

    // ---- employee pay configuration ---------------------------------------------------------------------------------------------------
    /** Configuration in force on {@code asOf} (default today) with the full version history. Admin and hr_payroll. */
    public EmployeePay get(TenantContext ctx, String employeeId, LocalDate asOf) {
        requireRead(ctx);
        return tx.execute(ctx, () -> load(ctx, employeeId, asOf == null ? today() : asOf));
    }

    /** The caller's OWN record: the employee linked to their login subject. 404 when none is linked (never another person's). */
    public EmployeePay me(TenantContext ctx, LocalDate asOf) {
        requireSelf(ctx);
        return tx.execute(ctx, () -> {
            String id = repo.employeeIdOfSubject(ctx.tenantId(), ctx.actorId()).orElseThrow(() -> new WorkforceException(Kind.NOT_FOUND, "no employee record is linked to this login"));
            return load(ctx, id, asOf == null ? today() : asOf);
        });
    }

    private EmployeePay load(TenantContext ctx, String employeeId, LocalDate asOf) {
        EmployeeRef e = employee(ctx, employeeId);
        Row row = repo.row(ctx.tenantId(), employeeId, asOf).orElse(new Row(e.id(), e.employeeNumber(), e.fullName(), e.facilityId(), null, null));   // an offboarded employee has no row: shown with none in force
        return new EmployeePay(e, asOf, row, repo.history(ctx.tenantId(), employeeId));
    }

    /** Employees with the configuration in force on {@code asOf} (default today); {@code config} is null where none is configured. */
    public List<Row> list(TenantContext ctx, LocalDate asOf) {
        requireRead(ctx);
        return tx.execute(ctx, () -> repo.rows(ctx.tenantId(), asOf == null ? today() : asOf).stream().filter(r -> ctx.canAccessFacility(r.facilityId())).toList());
    }

    public Upserted<Config> upsert(TenantContext ctx, String employeeId, ConfigInput in) {
        requireWrite(ctx);
        return tx.execute(ctx, () -> {
            EmployeeRef e = employee(ctx, employeeId);
            if (in == null || in.effectiveFrom() == null || in.components() == null) throw new WorkforceException(Kind.INVALID, "effectiveFrom and the pay components are required");
            return write(ctx, e, in.effectiveFrom(), in.components(), blank(in.note()), in.expectedVersion());
        });
    }

    private Upserted<Config> write(TenantContext ctx, EmployeeRef e, LocalDate from, Components c, String note, Long expectedVersion) {
        if (e.offboarded()) throw new WorkforceException(Kind.INVALID, "an offboarded employee has no pay configuration");
        if (note != null && note.length() > 500) throw new WorkforceException(Kind.INVALID, "note is at most 500 characters");
        if (c.gradeCode() != null) {
            if (c.baseSalaryXaf() == null && repo.scaleInForce(ctx.tenantId(), c.gradeCode(), from).isEmpty())
                throw new WorkforceException(Kind.INVALID, "grade " + c.gradeCode() + " has no scale amount in force on " + from + ": define the grade first or give a base salary");
            if (c.baseSalaryXaf() != null && !repo.gradeExists(ctx.tenantId(), c.gradeCode())) throw new WorkforceException(Kind.INVALID, "grade " + c.gradeCode() + " is not defined: add it to the pay scales first");
        }
        long currentNo = repo.latestVersion(ctx.tenantId(), e.id()).map(Config::versionNo).orElse(0);
        if (expectedVersion != null && expectedVersion != currentNo) throw new WorkforceException(Kind.VERSION_CONFLICT, "pay configuration changed concurrently (current version " + currentNo + ")");
        Optional<Config> same = repo.latestAtDate(ctx.tenantId(), e.id(), from);
        if (same.isPresent() && same.get().c().equals(c)) return new Upserted<>(same.get(), false);   // idempotent replay
        Config cfg = new Config(UUID.randomUUID().toString(), e.id(), (int) currentNo + 1, from, c, note, now(), ctx.actorId());
        insertUnique(() -> repo.insertConfig(ctx.tenantId(), cfg), "pay configuration of " + e.employeeNumber());
        audit.record(ctx, e.facilityId(), "UPDATE_STAFF", e.id(), "Pay configuration version " + cfg.versionNo() + " effective " + from + " for " + e.id());
        return new Upserted<>(cfg, true);
    }

    /** Declares which login subject is this employee (so the employee can read their own pay record). */
    public void link(TenantContext ctx, String employeeId, String subjectId) {
        requireWrite(ctx);
        String subject = blank(subjectId);
        if (subject == null || subject.length() > 120) throw new WorkforceException(Kind.INVALID, "subjectId is required (at most 120 characters)");
        tx.execute(ctx, () -> {
            EmployeeRef e = employee(ctx, employeeId);
            Optional<String> other = repo.employeeIdOfSubject(ctx.tenantId(), subject);
            if (other.isPresent() && !other.get().equals(e.id())) throw new WorkforceException(Kind.INVALID, "that login is already linked to another employee");
            repo.saveLink(ctx.tenantId(), e.id(), subject, now(), ctx.actorId());
            audit.record(ctx, e.facilityId(), "UPDATE_STAFF", e.id(), "Linked a login to employee " + e.id());
            return null;
        });
    }

    // ---- period settings ------------------------------------------------------------------------------------------------------------------
    public Optional<Settings> settings(TenantContext ctx) {
        requireRead(ctx);
        return tx.execute(ctx, () -> repo.settings(ctx.tenantId()));
    }

    public Settings saveSettings(TenantContext ctx, SettingsInput in) {
        requireWrite(ctx);
        if (in == null) throw new WorkforceException(Kind.INVALID, "settings are required");
        if (in.payDayOfMonth() != null && (in.payDayOfMonth() < 1 || in.payDayOfMonth() > 31)) throw new WorkforceException(Kind.INVALID, "payDayOfMonth must be between 1 and 31");
        String method = blank(in.defaultPaymentMethod());
        if (method != null && method.length() > 100) throw new WorkforceException(Kind.INVALID, "defaultPaymentMethod is at most 100 characters");
        return tx.execute(ctx, () -> {
            Optional<Settings> cur = repo.settings(ctx.tenantId());
            long currentVersion = cur.map(Settings::version).orElse(0L);
            if (in.expectedVersion() != null && in.expectedVersion() != currentVersion) throw new WorkforceException(Kind.VERSION_CONFLICT, "pay period settings changed concurrently (current version " + currentVersion + ")");
            repo.saveSettings(ctx.tenantId(), new Settings("monthly", in.payDayOfMonth(), method, now(), ctx.actorId(), 0), cur.isEmpty());
            audit.record(ctx, null, "UPDATE_SYSTEM_CONFIG", "pay-period-settings", "Pay period settings updated");
            return repo.settings(ctx.tenantId()).orElseThrow();
        });
    }

    // ---- readiness -------------------------------------------------------------------------------------------------------------------------
    /** Every active employee with no usable pay configuration on {@code asOf}, and what else is not set up yet. Nothing is invented for them. */
    public Readiness readiness(TenantContext ctx, LocalDate asOf) {
        requireRead(ctx);
        LocalDate on = asOf == null ? today() : asOf;
        return tx.execute(ctx, () -> {
            List<Row> rows = repo.rows(ctx.tenantId(), on).stream().filter(r -> ctx.canAccessFacility(r.facilityId())).toList();
            List<Gap> gaps = new ArrayList<>();
            for (Row r : rows) {
                if (r.config() == null) { gaps.add(new Gap(r.employeeId(), r.employeeNumber(), r.fullName(), "NO_PAY_CONFIGURATION")); }
                else if (r.baseXaf() == null) { gaps.add(new Gap(r.employeeId(), r.employeeNumber(), r.fullName(), "NO_BASE_SALARY")); }
            }
            List<Gap> shown = gaps.size() > 500 ? gaps.subList(0, 500) : gaps;
            return new Readiness(!rows.isEmpty() && gaps.isEmpty(), on, rows.size(), rows.size() - gaps.size(), gaps.size(), List.copyOf(shown), gaps.size() > 500,
                    (int) repo.scales(ctx.tenantId(), on, false).size(), repo.settings(ctx.tenantId()).isPresent());
        });
    }

    // ---- CSV -------------------------------------------------------------------------------------------------------------------------------
    /** One row per active employee: the configuration in force on {@code asOf}, blank cells where none is configured (ready to fill and import back). Audited (EXPORT_DATA). */
    public String exportCsv(TenantContext ctx, LocalDate asOf) {
        requireRead(ctx);
        LocalDate on = asOf == null ? today() : asOf;
        return tx.execute(ctx, () -> {
            StringBuilder sb = new StringBuilder(EXPORT_HEADER).append("\r\n");
            for (Row r : repo.rows(ctx.tenantId(), on)) {
                if (!ctx.canAccessFacility(r.facilityId())) continue;
                Config c = r.config();
                Components k = c == null ? null : c.c();
                String[] cells = {r.employeeNumber(), r.fullName(), c == null ? "" : c.effectiveFrom().toString(), k == null ? "" : nz(k.gradeCode()), k == null || k.baseSalaryXaf() == null ? "" : k.baseSalaryXaf().toString(),
                        k == null ? "" : String.valueOf(k.onCallAllowanceXaf()), k == null ? "" : String.valueOf(k.clinicalRiskAllowanceXaf()), k == null ? "" : String.valueOf(k.transportHousingAllowanceXaf()),
                        k == null ? "" : String.valueOf(k.otherAllowancesXaf()), k == null ? "" : String.valueOf(k.bonusXaf()), k == null ? "" : String.valueOf(k.fixedDeductionsXaf()),
                        k == null ? "" : String.valueOf(k.overtimeRatePerHourXaf()), c == null ? "" : nz(c.note())};
                for (int i = 0; i < cells.length; i++) { if (i > 0) sb.append(','); sb.append(PayCsv.cell(cells[i])); }
                sb.append("\r\n");
            }
            audit.record(ctx, null, "EXPORT_DATA", "pay-configuration", "Exported the pay configuration");
            return sb.toString();
        });
    }

    private static final class RowReject extends RuntimeException {
        RowReject(String m) { super(m); }
    }

    /**
     * Imports pay configurations from CSV. Header (any order, case-insensitive): {@code employeeNumber} and {@code effectiveFrom} (yyyy-MM-dd) are required; {@code gradeCode}, {@code baseSalaryXaf} (one of the two
     * is required), {@code onCallAllowanceXaf}, {@code clinicalRiskAllowanceXaf}, {@code transportHousingAllowanceXaf}, {@code otherAllowancesXaf}, {@code bonusXaf}, {@code fixedDeductionsXaf},
     * {@code overtimeRatePerHourXaf}, {@code note} are optional (blank amount = 0); {@code fullName} is ignored. A row with no effective date and no amounts is "not filled yet" and skipped. Whole XAF only.
     * Dry run lists every rejected row with its reason and writes nothing. Apply is all or nothing (any rejected row aborts it) and idempotent (a row equal to the newest version for its date is unchanged);
     * every created version is audited.
     */
    public ImportResult importCsv(TenantContext ctx, String csv, boolean dryRun) {
        requireWrite(ctx);
        List<List<String>> rows = parse(csv);
        List<String> header = rows.get(0).stream().map(h -> h.trim().toLowerCase(Locale.ROOT)).toList();
        int cNum = header.indexOf("employeenumber"), cFrom = header.indexOf("effectivefrom"), cGrade = header.indexOf("gradecode"), cBase = header.indexOf("basesalaryxaf"), cOnCall = header.indexOf("oncallallowancexaf"),
                cRisk = header.indexOf("clinicalriskallowancexaf"), cTrans = header.indexOf("transporthousingallowancexaf"), cOther = header.indexOf("otherallowancesxaf"), cBonus = header.indexOf("bonusxaf"),
                cDed = header.indexOf("fixeddeductionsxaf"), cOt = header.indexOf("overtimerateperhourxaf"), cNote = header.indexOf("note");
        if (cNum < 0 || cFrom < 0) throw new WorkforceException(Kind.INVALID, "csv header must contain employeeNumber and effectiveFrom");
        if (rows.size() - 1 > MAX_ROWS) throw new WorkforceException(Kind.INVALID, "at most " + MAX_ROWS + " rows per import");
        return tx.execute(ctx, () -> {
            List<Reject> rejects = new ArrayList<>();
            Map<String, EmployeeRef> byNumber = new HashMap<>();
            Set<String> seen = new HashSet<>();
            int created = 0, unchanged = 0, skipped = 0, rejected = 0, any = 0;
            for (int r = 1; r < rows.size(); r++) {
                List<String> f = rows.get(r);
                if (f.stream().allMatch(String::isBlank)) continue;
                any++;
                try {
                    String number = cell(f, cNum);
                    if (number == null) throw new RowReject("employeeNumber is required");
                    String from = cell(f, cFrom);
                    boolean noAmounts = cell(f, cGrade) == null && cell(f, cBase) == null && cell(f, cOnCall) == null && cell(f, cRisk) == null && cell(f, cTrans) == null && cell(f, cOther) == null
                            && cell(f, cBonus) == null && cell(f, cDed) == null && cell(f, cOt) == null;
                    if (from == null && noAmounts) { skipped++; continue; }   // not filled in yet (an exported row of an unconfigured employee)
                    if (from == null) throw new RowReject("effectiveFrom is required (yyyy-MM-dd)");
                    LocalDate date;
                    try { date = LocalDate.parse(from); } catch (DateTimeParseException ex) { throw new RowReject("effectiveFrom must be a date yyyy-MM-dd"); }
                    EmployeeRef e = byNumber.computeIfAbsent(number, n -> repo.employeeByNumber(ctx.tenantId(), n).orElse(null));
                    if (e == null) throw new RowReject("unknown employeeNumber " + number);
                    if (!ctx.canAccessFacility(e.facilityId())) throw new RowReject("employee " + number + " is outside your facilities");
                    if (!seen.add(e.id() + "|" + date)) throw new RowReject("employee " + number + " appears twice for " + date + " in this file");
                    Components comps;
                    try {
                        comps = new Components(cell(f, cGrade), whole(cell(f, cBase), "baseSalaryXaf"), whole0(cell(f, cOnCall), "onCallAllowanceXaf"), whole0(cell(f, cRisk), "clinicalRiskAllowanceXaf"),
                                whole0(cell(f, cTrans), "transportHousingAllowanceXaf"), whole0(cell(f, cOther), "otherAllowancesXaf"), whole0(cell(f, cBonus), "bonusXaf"), whole0(cell(f, cDed), "fixedDeductionsXaf"),
                                whole0(cell(f, cOt), "overtimeRatePerHourXaf"));
                    } catch (PayValidationException ex) { throw new RowReject(ex.getMessage()); }
                    String note = blank(cell(f, cNote));
                    Upserted<Config> u;
                    try {
                        if (dryRun) u = dryRow(ctx, e, date, comps);
                        else u = write(ctx, e, date, comps, note, null);
                    } catch (WorkforceException ex) {
                        if (ex.kind() == Kind.INVALID) throw new RowReject(ex.getMessage());
                        throw ex;
                    }
                    if (u.created()) created++; else unchanged++;
                } catch (RowReject ex) {
                    rejected++;
                    if (rejects.size() < MAX_REJECTS) rejects.add(new Reject(r, ex.getMessage()));
                }
            }
            if (any == 0) throw new WorkforceException(Kind.INVALID, "nothing to import");
            if (!dryRun && rejected > 0) {
                StringBuilder why = new StringBuilder(rejected + " row(s) rejected, nothing was imported (run a dry run to see them all): ");
                for (int i = 0; i < Math.min(5, rejects.size()); i++) why.append(i > 0 ? "; " : "").append("row ").append(rejects.get(i).row()).append(": ").append(rejects.get(i).reason());
                throw new WorkforceException(Kind.INVALID, why.toString());   // the transaction rolls back every earlier row of this file
            }
            if (!dryRun) audit.record(ctx, null, "IMPORT_DATA", "pay-configuration", "Imported pay configuration: " + created + " created, " + unchanged + " unchanged, " + skipped + " skipped");
            return new ImportResult(dryRun, created, unchanged, skipped, rejected, rejects, rejected > rejects.size());
        });
    }

    /** The same checks as {@link #write} without inserting: reports whether the row would create a version. */
    private Upserted<Config> dryRow(TenantContext ctx, EmployeeRef e, LocalDate from, Components c) {
        if (e.offboarded()) throw new WorkforceException(Kind.INVALID, "an offboarded employee has no pay configuration");
        if (c.gradeCode() != null) {
            if (c.baseSalaryXaf() == null && repo.scaleInForce(ctx.tenantId(), c.gradeCode(), from).isEmpty())
                throw new WorkforceException(Kind.INVALID, "grade " + c.gradeCode() + " has no scale amount in force on " + from + ": define the grade first or give a base salary");
            if (c.baseSalaryXaf() != null && !repo.gradeExists(ctx.tenantId(), c.gradeCode())) throw new WorkforceException(Kind.INVALID, "grade " + c.gradeCode() + " is not defined: add it to the pay scales first");
        }
        Optional<Config> same = repo.latestAtDate(ctx.tenantId(), e.id(), from);
        if (same.isPresent() && same.get().c().equals(c)) return new Upserted<>(same.get(), false);
        return new Upserted<>(null, true);
    }

    // ---- helpers ---------------------------------------------------------------------------------------------------------------------------
    private EmployeeRef employee(TenantContext ctx, String employeeId) {
        EmployeeRef e = repo.employee(ctx.tenantId(), employeeId).orElseThrow(() -> new WorkforceException(Kind.NOT_FOUND, "employee not found"));
        if (!ctx.canAccessFacility(e.facilityId())) throw new WorkforceException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        return e;
    }

    private static void insertUnique(Runnable insert, String what) {
        try {
            insert.run();
        } catch (org.springframework.dao.DuplicateKeyException ex) {
            throw new WorkforceException(Kind.VERSION_CONFLICT, what + " changed concurrently; reload and try again");
        }
    }

    private static List<List<String>> parse(String csv) {
        if (csv == null || csv.isBlank()) throw new WorkforceException(Kind.INVALID, "provide csv");
        try {
            List<List<String>> rows = PayCsv.rows(csv);
            if (rows.isEmpty()) throw new WorkforceException(Kind.INVALID, "empty csv");
            return rows;
        } catch (IllegalArgumentException e) {
            throw new WorkforceException(Kind.INVALID, e.getMessage());
        }
    }

    private static String cell(List<String> f, int i) {
        if (i < 0 || i >= f.size()) return null;
        String v = f.get(i).trim();
        return v.isEmpty() ? null : v;
    }

    private static Long whole(String v, String what) {
        if (v == null) return null;
        if (!v.matches("^[0-9]{1,10}$")) throw new RowReject(what + " must be a whole number of XAF (digits only: no decimals, spaces, separators or sign)");
        return Long.parseLong(v);
    }

    private static long whole0(String v, String what) { Long x = whole(v, what); return x == null ? 0 : x; }

    private static <T> T valid(java.util.function.Supplier<T> s) {
        try {
            return s.get();
        } catch (PayValidationException e) {
            throw new WorkforceException(Kind.INVALID, e.getMessage());
        }
    }

    private static String nz(String s) { return s == null ? "" : s; }
    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    private LocalDate today() { return LocalDate.now(clock.withZone(ZoneOffset.UTC)); }
    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new WorkforceException(Kind.FORBIDDEN, "role not permitted");
    }
}
