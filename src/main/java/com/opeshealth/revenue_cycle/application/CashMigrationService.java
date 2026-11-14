package com.opeshealth.revenue_cycle.application;

import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.migration.MigrationRuns;
import com.opeshealth.platform.application.migration.Reconciliation;
import com.opeshealth.platform.application.migration.Reconciliation.EntityRun;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.revenue_cycle.application.RevenueException.Kind;
import com.opeshealth.revenue_cycle.domain.Cash.*;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.opeshealth.platform.application.migration.Reconciliation.blank;
import static com.opeshealth.platform.application.migration.Reconciliation.len;
import static com.opeshealth.platform.application.migration.Reconciliation.n;
import static com.opeshealth.platform.application.migration.Reconciliation.nz;
import static com.opeshealth.platform.application.migration.Reconciliation.required;
import static com.opeshealth.platform.application.migration.Reconciliation.validId;

/**
 * Imports legacy payer conventions, letters of guarantee (PEC) and CLOSED cashier shifts ({@code state.payerConventions}, {@code state.lettersOfGuarantee},
 * {@code state.cashierShifts}). Admin only; idempotent (existing ids skipped, never overwritten); validating; reconciled through {@link Reconciliation}.
 *
 * <p>Letters: the legacy record only carried a consumed TOTAL, no history. The total is rebuilt as ONE append-only ledger entry (reference
 * {@code legacy-import}, dated at the letter's issue date, actor {@code legacy-import}) so that the ledger always adds up to the letter; the reconciliation
 * line of a letter includes the ledger sum read back from the database. Inconsistent letters are rejected (consumed above the ceiling, "exhausted" without
 * consumed = ceiling, "active" with the ceiling already reached).
 *
 * <p>Shifts: only closed shifts are imported. An OPEN legacy shift is rejected: nothing in the legacy data links payments to it, so the imported tallies could
 * never be reconciled, and importing it open could collide with the one-open-shift-per-cashier rule; it must be closed in the legacy app first. A closed shift
 * must carry counted cash and a supervisor sign-off, its expected cash (float + cash - refunds) and variance are RECOMPUTED and any disagreement with the legacy
 * figures, or a status that does not match the variance, rejects the record. The legacy cashier id is stored as {@code legacy:<id>}.
 *
 * <p>Numbering counters are raised past the imported conventions (CONV-CMR-YYYY-NN), PEC numbers (PEC-CM-YYYY-N) and shift codes (CSH-YYYYMMDD-NN).
 */
public class CashMigrationService {
    public static final String MODULE = "revenue_cycle_cash";
    public static final String LEGACY_ACTOR = "legacy-import";
    private static final Pattern CONV = Pattern.compile("^CONV-CMR-(\\d{4})-(\\d+)$"), PEC = Pattern.compile("^PEC-CM-(\\d{4})-(\\d+)$"), SHIFT = Pattern.compile("^CSH-(\\d{8})-(\\d+)$");

    public record LegacyConvention(String id, String conventionCode, String payerName, String payerType, Double negotiatedDiscountPct, Double defaultCoPayPct, Double annualCeilingPerBeneficiaryXaf,
                                   String claimSubmissionChannel, Double paymentTermsDays, String validFrom, String validUntil, String status, String contactPerson, String contactPhone) {}
    public record LegacyLetter(String id, String pecNumber, String patientId, String patientName, String payerName, String conventionId, Double coveragePct, Double ceilingAmountXaf, Double consumedAmountXaf,
                               List<String> coveredServices, String issuedAt, String expiresAt, String authorizedBy, String diagnosisCode, String status, String notes) {}
    public record LegacyShift(String id, String shiftCode, String cashierId, String cashierName, String deskName, String openedAt, String closedAt, String status, Double openingFloatXaf, Double cashCollectedXaf,
                              Double mtnMomoCollectedXaf, Double orangeMoneyCollectedXaf, Double insurancePecVouchersXaf, Double refundsDisbursedXaf, Double expectedClosingCashXaf,
                              Double countedPhysicalCashXaf, Double varianceXaf, String supervisorSignOff, String notes) {}
    public record LegacyExport(List<LegacyConvention> conventions, List<LegacyLetter> letters, List<LegacyShift> shifts) {}

    private final TenantScopedTransactions tx;
    private final CashRepository repo;
    private final PatientDirectory patients;
    private final RevenueEvents events;
    private final MigrationRuns runs;
    private final Clock clock;

    public CashMigrationService(TenantScopedTransactions tx, CashRepository repo, PatientDirectory patients, RevenueEvents events, MigrationRuns runs, Clock clock) {
        this.tx = tx; this.repo = repo; this.patients = patients; this.events = events; this.runs = runs; this.clock = clock;
    }

    public Reconciliation.Report run(TenantContext ctx, String facilityId, LegacyExport export, boolean dryRun) {
        if (!ctx.hasRole("admin")) throw new RevenueException(Kind.FORBIDDEN, "role not permitted");
        if (facilityId == null || facilityId.isBlank()) throw new RevenueException(Kind.INVALID, "facilityId is required");
        if (!ctx.canAccessFacility(facilityId)) throw new RevenueException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        List<LegacyConvention> convs = nz(export == null ? null : export.conventions());
        List<LegacyLetter> lets = nz(export == null ? null : export.letters());
        List<LegacyShift> shifts = nz(export == null ? null : export.shifts());
        try {
            Reconciliation.checkSizes(convs, lets, shifts);
        } catch (IllegalArgumentException e) {
            throw new RevenueException(Kind.INVALID, e.getMessage());
        }
        return tx.execute(ctx, () -> {
            String runId = UUID.randomUUID().toString();
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            Map<String, Convention> acceptedConventions = new HashMap<>();
            Map<String, long[]> maxNumber = new HashMap<>();   // "CONV|2026" or "PEC|2026" or "CSH|<facility>|20260101" -> {max}

            EntityRun ce = new EntityRun("payerConventions", convs.size());
            Set<String> codes = new HashSet<>();
            for (LegacyConvention lc : convs) {
                String id = lc == null ? null : lc.id();
                try {
                    Convention c = toConvention(lc, now);
                    Optional<Convention> existing = acceptedConventions.containsKey(c.id()) ? Optional.of(acceptedConventions.get(c.id())) : repo.findConvention(ctx.tenantId(), c.id());
                    if (existing.isPresent()) {
                        acceptedConventions.putIfAbsent(c.id(), existing.get());
                        ce.skip(identity(c), identity(existing.get()));
                        continue;
                    }
                    if (!codes.add(c.code()) || repo.conventionCodeTaken(ctx.tenantId(), c.code())) { ce.reject(id, "convention code already used: " + c.code()); continue; }
                    acceptedConventions.put(c.id(), c);
                    track(maxNumber, "CONV|", CONV, c.code(), 1);
                    if (dryRun) { ce.imported(line(c), line(c)); continue; }
                    repo.insertConvention(ctx.tenantId(), c);
                    ce.imported(line(c), line(repo.findConvention(ctx.tenantId(), c.id()).orElseThrow()));
                } catch (RuntimeException e) {
                    ce.reject(id, e.getMessage());
                }
            }

            EntityRun le = new EntityRun("lettersOfGuarantee", lets.size());
            Set<String> pecNumbers = new HashSet<>(), acceptedLetters = new HashSet<>();
            Map<String, PatientSummary> cache = new HashMap<>();
            for (LegacyLetter ll : lets) {
                String id = ll == null ? null : ll.id();
                try {
                    Letter l = toLetter(ctx, facilityId, ll, acceptedConventions, cache);
                    Optional<Letter> existing = acceptedLetters.contains(l.id()) ? Optional.of(l) : repo.findLetter(ctx.tenantId(), l.id(), false);
                    if (existing.isPresent()) {
                        acceptedLetters.add(l.id());
                        le.skip(identity(l), identity(existing.get()));
                        continue;
                    }
                    if (!pecNumbers.add(l.pecNumber()) || repo.pecNumberTaken(ctx.tenantId(), l.pecNumber())) { le.reject(id, "PEC number already used: " + l.pecNumber()); continue; }
                    acceptedLetters.add(l.id());
                    track(maxNumber, "PEC|", PEC, l.pecNumber(), 1);
                    if (dryRun) { le.imported(line(l, l.consumedAmountXaf()), line(l, l.consumedAmountXaf())); continue; }
                    repo.insertLetter(ctx.tenantId(), l);
                    if (l.consumedAmountXaf() > 0) {
                        repo.insertConsumption(ctx.tenantId(), l.id(), l.facilityId(), l.consumedAmountXaf(), "legacy-import", LEGACY_ACTOR, l.issuedAt().atStartOfDay().toInstant(ZoneOffset.UTC));
                    }
                    long ledger = repo.consumptionsOf(ctx.tenantId(), l.id()).stream().mapToLong(Long::longValue).sum();
                    le.imported(line(l, l.consumedAmountXaf()), line(repo.findLetter(ctx.tenantId(), l.id(), false).orElseThrow(), ledger));
                } catch (RuntimeException e) {
                    le.reject(id, e.getMessage());
                }
            }

            EntityRun se = new EntityRun("cashierShifts", shifts.size());
            Set<String> shiftCodes = new HashSet<>(), acceptedShifts = new HashSet<>();
            for (LegacyShift ls : shifts) {
                String id = ls == null ? null : ls.id();
                try {
                    Shift s = toShift(facilityId, ls);
                    Optional<Shift> existing = acceptedShifts.contains(s.id()) ? Optional.of(s) : repo.findShift(ctx.tenantId(), s.id(), false);
                    if (existing.isPresent()) {
                        acceptedShifts.add(s.id());
                        se.skip(identity(s), identity(existing.get()));
                        continue;
                    }
                    if (!shiftCodes.add(s.shiftCode()) || repo.shiftCodeTaken(ctx.tenantId(), s.shiftCode())) { se.reject(id, "shift code already used: " + s.shiftCode()); continue; }
                    acceptedShifts.add(s.id());
                    Matcher m = SHIFT.matcher(s.shiftCode());
                    if (m.matches()) track(maxNumber, "CSH|" + m.group(1) + "|", null, s.shiftCode(), 1);
                    if (dryRun) { se.imported(line(s), line(s)); continue; }
                    repo.insertClosedShift(ctx.tenantId(), s);
                    se.imported(line(s), line(repo.findShift(ctx.tenantId(), s.id(), false).orElseThrow()));
                } catch (RuntimeException e) {
                    se.reject(id, e.getMessage());
                }
            }

            if (!dryRun) {
                for (var e : maxNumber.entrySet()) {
                    String[] k = e.getKey().split("\\|");
                    long next = e.getValue()[0] + 1;
                    switch (k[0]) {
                        case "CONV" -> repo.ensureSequenceAtLeast(ctx.tenantId(), "", "convention", Integer.parseInt(k[1]), next);
                        case "PEC" -> repo.ensureSequenceAtLeast(ctx.tenantId(), "", "pec", Integer.parseInt(k[1]), Math.max(next, CashService.PEC_START));
                        case "CSH" -> repo.ensureSequenceAtLeast(ctx.tenantId(), facilityId, "shift-" + k[1], 0, next);
                        default -> { }
                    }
                }
            }
            var all = List.of(ce.finish(), le.finish(), se.finish());
            var report = new Reconciliation.Report(runId, MODULE, dryRun, facilityId, all, Reconciliation.reconciled(all));
            runs.save(ctx.tenantId(), runId, MODULE, facilityId, ctx.actorId(), dryRun, report);
            if (!dryRun) {
                events.publish(ctx, facilityId, runId, "migration_run", "revenue_cycle.cash_migration.completed",
                        "{\"runId\":\"" + runId + "\",\"conventions\":" + all.get(0).imported() + ",\"letters\":" + all.get(1).imported() + ",\"shifts\":" + all.get(2).imported() + "}");
            }
            return report;
        });
    }

    /** keyPrefix e.g. "CONV|"; for CONV/PEC the year is group 1 and the sequence group 2; for shifts the prefix already carries the day and group 2 is the sequence. */
    private static void track(Map<String, long[]> max, String keyPrefix, Pattern p, String number, int unused) {
        Matcher m = (p != null ? p : SHIFT).matcher(number);
        if (!m.matches()) return;
        long v;
        try {
            v = Long.parseLong(m.group(2));
        } catch (NumberFormatException e) {
            return;
        }
        String key = p == null ? keyPrefix : keyPrefix + m.group(1);
        long[] cell = max.computeIfAbsent(key, k -> new long[] {0});
        cell[0] = Math.max(cell[0], v);
    }

    private Convention toConvention(LegacyConvention lc, Instant now) {
        if (lc == null) throw new IllegalArgumentException("empty record");
        validId(lc.id());
        required(lc.conventionCode(), "conventionCode"); len(lc.conventionCode(), 40, "conventionCode");
        required(lc.payerName(), "payerName"); len(lc.payerName(), 200, "payerName");
        required(lc.payerType(), "payerType"); required(lc.claimSubmissionChannel(), "claimSubmissionChannel"); required(lc.status(), "status");
        len(lc.contactPerson(), 200, "contactPerson"); len(lc.contactPhone(), 60, "contactPhone");
        try {
            return new Convention(lc.id(), lc.conventionCode().trim(), lc.payerName(), PayerType.fromDb(lc.payerType()), (int) whole(lc.negotiatedDiscountPct(), "negotiatedDiscountPct"),
                    (int) whole(lc.defaultCoPayPct(), "defaultCoPayPct"), whole(lc.annualCeilingPerBeneficiaryXaf(), "annualCeilingPerBeneficiaryXaf"), Channel.fromDb(lc.claimSubmissionChannel()),
                    (int) whole(lc.paymentTermsDays(), "paymentTermsDays"), date(lc.validFrom(), "validFrom"), date(lc.validUntil(), "validUntil"), ConventionStatus.fromDb(lc.status()),
                    blank(lc.contactPerson()), blank(lc.contactPhone()), LEGACY_ACTOR, now, 1);
        } catch (CashValidationException e) {
            throw new IllegalArgumentException(e.getMessage());
        }
    }

    private Letter toLetter(TenantContext ctx, String facility, LegacyLetter ll, Map<String, Convention> conventions, Map<String, PatientSummary> cache) {
        if (ll == null) throw new IllegalArgumentException("empty record");
        validId(ll.id());
        required(ll.pecNumber(), "pecNumber"); len(ll.pecNumber(), 40, "pecNumber");
        required(ll.patientId(), "patientId"); required(ll.conventionId(), "conventionId"); required(ll.status(), "status");
        PatientSummary pt = cache.get(ll.patientId());
        if (pt == null) {
            pt = patients.find(ctx, ll.patientId()).orElseThrow(() -> new IllegalArgumentException("unknown patient " + ll.patientId()));
            cache.put(ll.patientId(), pt);
        }
        if (!facility.equals(pt.facilityId())) throw new IllegalArgumentException("patient " + ll.patientId() + " is registered in another facility");
        Convention conv = conventions.get(ll.conventionId());
        if (conv == null) conv = repo.findConvention(ctx.tenantId(), ll.conventionId()).orElseThrow(() -> new IllegalArgumentException("unknown convention " + ll.conventionId()));
        String name = blank(ll.patientName()) == null ? pt.fullName() : ll.patientName();
        String payer = blank(ll.payerName()) == null ? conv.payerName() : ll.payerName();
        len(name, 200, "patientName"); len(payer, 200, "payerName"); len(ll.authorizedBy(), 120, "authorizedBy"); len(ll.diagnosisCode(), 40, "diagnosisCode");
        long ceiling = whole(ll.ceilingAmountXaf(), "ceilingAmountXaf"), consumed = whole(ll.consumedAmountXaf() == null ? 0.0 : ll.consumedAmountXaf(), "consumedAmountXaf");
        if (consumed > ceiling) throw new IllegalArgumentException("consumedAmountXaf exceeds the ceiling");
        LetterStatus status = LetterStatus.fromDb(ll.status());
        if (status == LetterStatus.EXHAUSTED && consumed != ceiling) throw new IllegalArgumentException("an exhausted letter must have consumed = ceiling");
        if (status == LetterStatus.ACTIVE && ceiling > 0 && consumed >= ceiling) throw new IllegalArgumentException("an active letter cannot have reached its ceiling (consumed " + consumed + " of " + ceiling + ")");
        List<Service> services = new ArrayList<>();
        for (String s : nz(ll.coveredServices())) services.add(Service.fromDb(s));
        try {
            return new Letter(ll.id(), pt.facilityId(), ll.pecNumber().trim(), pt.id(), name, conv.id(), payer, (int) whole(ll.coveragePct(), "coveragePct"), ceiling, consumed, services, date(ll.issuedAt(), "issuedAt"),
                    date(ll.expiresAt(), "expiresAt"), LEGACY_ACTOR + ":" + n(blank(ll.authorizedBy())), blank(ll.diagnosisCode()), status, blank(ll.notes()), 1);
        } catch (CashValidationException e) {
            throw new IllegalArgumentException(e.getMessage());
        }
    }

    private Shift toShift(String facility, LegacyShift ls) {
        if (ls == null) throw new IllegalArgumentException("empty record");
        validId(ls.id());
        required(ls.status(), "status");
        ShiftStatus status = ShiftStatus.fromDb(ls.status());
        if (status == ShiftStatus.OPEN) throw new IllegalArgumentException("open shifts are not imported: close the shift in the legacy app first (its payments cannot be linked, and an open import could break the one-open-shift-per-cashier rule)");
        required(ls.shiftCode(), "shiftCode"); len(ls.shiftCode(), 40, "shiftCode");
        required(ls.cashierId(), "cashierId"); len(ls.cashierId(), 100, "cashierId"); len(ls.cashierName(), 200, "cashierName"); len(ls.deskName(), 120, "deskName"); len(ls.supervisorSignOff(), 200, "supervisorSignOff");
        required(ls.supervisorSignOff(), "supervisorSignOff");
        if (ls.countedPhysicalCashXaf() == null) throw new IllegalArgumentException("countedPhysicalCashXaf is required on a closed shift");
        Instant opened = instant(ls.openedAt(), "openedAt"), closed = instant(ls.closedAt(), "closedAt");
        if (closed.isBefore(opened)) throw new IllegalArgumentException("closedAt is before openedAt");
        long float0 = whole(ls.openingFloatXaf(), "openingFloatXaf"), cash = whole(orZero(ls.cashCollectedXaf()), "cashCollectedXaf"), mtn = whole(orZero(ls.mtnMomoCollectedXaf()), "mtnMomoCollectedXaf"),
                orange = whole(orZero(ls.orangeMoneyCollectedXaf()), "orangeMoneyCollectedXaf"), ins = whole(orZero(ls.insurancePecVouchersXaf()), "insurancePecVouchersXaf"),
                refunds = whole(orZero(ls.refundsDisbursedXaf()), "refundsDisbursedXaf"), counted = whole(ls.countedPhysicalCashXaf(), "countedPhysicalCashXaf");
        long expected = float0 + cash - refunds;
        if (ls.expectedClosingCashXaf() != null && whole(ls.expectedClosingCashXaf(), "expectedClosingCashXaf") != expected) {
            throw new IllegalArgumentException("expectedClosingCashXaf " + ls.expectedClosingCashXaf().longValue() + " is not float + cash - refunds (" + expected + ")");
        }
        long variance = counted - expected;
        if (ls.varianceXaf() != null && ls.varianceXaf() != Math.rint(ls.varianceXaf())) throw new IllegalArgumentException("varianceXaf must be a whole number");
        if (ls.varianceXaf() != null && ls.varianceXaf().longValue() != variance) throw new IllegalArgumentException("varianceXaf " + ls.varianceXaf().longValue() + " is not counted - expected (" + variance + ")");
        ShiftStatus expectedStatus = variance == 0 ? ShiftStatus.CLOSED_BALANCED : ShiftStatus.CLOSED_VARIANCE;
        if (status != expectedStatus) throw new IllegalArgumentException("status " + status.db() + " does not match the variance " + variance);
        String name = blank(ls.cashierName()) == null ? "legacy:" + ls.cashierId() : ls.cashierName();
        try {
            return new Shift(ls.id(), facility, ls.shiftCode().trim(), "legacy:" + ls.cashierId(), name, n(ls.deskName()), opened, closed, status, float0, cash, mtn, orange, ins, refunds, counted, variance,
                    ls.supervisorSignOff().trim(), blank(ls.notes()), 1);
        } catch (CashValidationException e) {
            throw new IllegalArgumentException(e.getMessage());
        }
    }

    private static double orZero(Double d) { return d == null ? 0.0 : d; }

    private static long whole(Double d, String field) {
        if (d == null) throw new IllegalArgumentException(field + " is required");
        if (d.isNaN() || d.isInfinite() || d != Math.rint(d)) throw new IllegalArgumentException(field + " must be a whole number (no fractions are rounded)");
        if (d < 0) throw new IllegalArgumentException(field + " cannot be negative");
        if (d > 9.0e15) throw new IllegalArgumentException(field + " is too large");
        return d.longValue();
    }

    private static Instant instant(String s, String field) {
        if (s == null || s.isBlank()) throw new IllegalArgumentException(field + " is required");
        try {
            return s.length() == 10 ? LocalDate.parse(s).atStartOfDay().toInstant(ZoneOffset.UTC) : Instant.parse(s).truncatedTo(ChronoUnit.MICROS);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("invalid " + field);
        }
    }

    private static LocalDate date(String s, String field) {
        if (s == null || s.isBlank()) throw new IllegalArgumentException(field + " is required");
        try {
            return LocalDate.parse(s.substring(0, Math.min(10, s.length())));
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("invalid " + field);
        }
    }

    // ---- canonical lines ----------------------------------------------------------------------------------------------------
    static String line(Convention c) {
        return String.join("|", "CONV", c.id(), c.code(), c.payerName(), c.payerType().db(), String.valueOf(c.negotiatedDiscountPct()), String.valueOf(c.defaultCoPayPct()), String.valueOf(c.annualCeilingPerBeneficiaryXaf()),
                c.channel().db(), String.valueOf(c.paymentTermsDays()), c.validFrom().toString(), c.validUntil().toString(), c.status().db(), n(c.contactPerson()), n(c.contactPhone()));
    }

    static String identity(Convention c) { return String.join("|", "CONV-ID", c.id(), c.code(), c.payerName()); }

    /** {@code ledgerXaf}: the consumption ledger total (source side: the legacy consumed amount that will be written as one entry; target side: the sum read back). */
    static String line(Letter l, long ledgerXaf) {
        return String.join("|", "PEC", l.id(), l.pecNumber(), l.patientId(), l.patientName(), l.conventionId(), l.payerName(), String.valueOf(l.coveragePct()), String.valueOf(l.ceilingAmountXaf()),
                String.valueOf(l.consumedAmountXaf()), String.valueOf(ledgerXaf), l.coveredServices().stream().map(Service::db).sorted().toList().toString(), l.issuedAt().toString(), l.expiresAt().toString(),
                l.authorizedByActor(), n(l.diagnosisCode()), l.status().db(), n(l.notes()));
    }

    /** Skipped letters compare identity only: consumption and status legitimately move after the import. */
    static String identity(Letter l) { return String.join("|", "PEC-ID", l.id(), l.pecNumber(), l.patientId(), String.valueOf(l.ceilingAmountXaf())); }

    static String line(Shift s) {
        return String.join("|", "SHIFT", s.id(), s.shiftCode(), n(s.facilityId()), s.cashierActor(), s.cashierName(), s.deskName(), String.valueOf(s.openedAt().toEpochMilli()), String.valueOf(s.closedAt() == null ? 0 : s.closedAt().toEpochMilli()),
                s.status().db(), String.valueOf(s.openingFloatXaf()), String.valueOf(s.cashCollectedXaf()), String.valueOf(s.mtnMomoCollectedXaf()), String.valueOf(s.orangeMoneyCollectedXaf()), String.valueOf(s.insurancePecVouchersXaf()),
                String.valueOf(s.refundsDisbursedXaf()), String.valueOf(s.expectedClosingCashXaf()), String.valueOf(s.countedPhysicalCashXaf()), String.valueOf(s.varianceXaf()), n(s.supervisorSignOff()), n(s.notes()));
    }

    static String identity(Shift s) { return String.join("|", "SHIFT-ID", s.id(), s.shiftCode(), s.cashierActor()); }
}
