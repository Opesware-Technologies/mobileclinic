package com.opeshealth.revenue_cycle.application;

import com.opeshealth.platform.application.AuditRecorder;
import com.opeshealth.patient_access.application.PatientSummary;
import com.opeshealth.platform.application.IdempotencyKeys;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.revenue_cycle.application.CashRepository.Page;
import com.opeshealth.revenue_cycle.application.RevenueException.Kind;
import com.opeshealth.revenue_cycle.domain.Cash.*;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Payer conventions, letters of guarantee (PEC) and cashier shifts. Roles are placeholders (D40): write = admin (no cashier/billing/supervisor role exists yet);
 * read = admin|clinician|saas_admin. Numbering: CONV-CMR-YYYY-NN (tenant-wide, from 1), PEC-CM-YYYY-NNNN (tenant-wide, from 8841), CSH-YYYYMMDD-NN (per facility and day, from 1);
 * TypeScript derived them from list length and hard-coded 2026.
 */
public class CashService {
    /** Tenant audit trail (D250); wired by the module configuration, {@link AuditRecorder#NONE} only where a test builds the service by hand. */
    private AuditRecorder audit = AuditRecorder.NONE;

    /** Wires the audit trail (D250). Returns this service. */
    public CashService withAudit(AuditRecorder audit) {
        this.audit = java.util.Objects.requireNonNull(audit, "audit");
        return this;
    }

    private com.opeshealth.platform.application.RulePolicies policies = com.opeshealth.platform.application.RulePolicies.LEGACY;

    public CashService withRulePolicies(com.opeshealth.platform.application.RulePolicies policies) { this.policies = java.util.Objects.requireNonNull(policies, "policies"); return this; }

    public static final Set<String> READ_ROLES = Set.of("admin", "clinician", "saas_admin");
    public static final Set<String> WRITE_ROLES = Set.of("admin");
    /** Cashier-shift reconciliation reads: READ_ROLES plus the read-only accountant (conventions and letters stay READ_ROLES). */
    public static final Set<String> SHIFT_READ_ROLES = Set.of("admin", "clinician", "saas_admin", "accountant");
    /** Pharmacy audit (section 6): the cashier opens and closes THEIR OWN shift (the shift's cashier is the signed-in user, as it always was for the opener); admin may still close any shift. */
    public static final Set<String> SHIFT_WRITE_ROLES = Set.of("admin", "cashier");
    /** GET /cashier-shifts/current (and a cashier's own GET /cashier-shifts/{id}): the caller's own shift. */
    public static final Set<String> OWN_SHIFT_ROLES = Set.of("admin", "cashier");
    /** The id that names the caller's own open shift. */
    public static final String CURRENT = "current";
    public static final long PEC_START = 8841;

    public record ConventionInput(String payerName, PayerType payerType, int negotiatedDiscountPct, int defaultCoPayPct, long annualCeilingPerBeneficiaryXaf, Channel channel, int paymentTermsDays,
                                  LocalDate validFrom, LocalDate validUntil, ConventionStatus status, String contactPerson, String contactPhone) {}
    public record LetterInput(String patientId, String conventionId, int coveragePct, long ceilingAmountXaf, List<Service> coveredServices, LocalDate issuedAt, LocalDate expiresAt, String diagnosisCode, String notes) {}
    public record ShiftInput(String facilityId, String cashierName, String deskName, long openingFloatXaf, String notes) {}

    private final TenantScopedTransactions tx;
    private final CashRepository repo;
    private final PatientDirectory patients;
    private final RevenueEvents events;
    private final IdempotencyKeys idempotency;
    private final Clock clock;

    public CashService(TenantScopedTransactions tx, CashRepository repo, PatientDirectory patients, RevenueEvents events, IdempotencyKeys idempotency, Clock clock) {
        this.tx = tx; this.repo = repo; this.patients = patients; this.events = events; this.idempotency = idempotency; this.clock = clock;
    }

    // ---- conventions ------------------------------------------------------------------------------------------------------
    public Convention registerConvention(TenantContext ctx, ConventionInput in, String key) {
        requireRole(ctx, WRITE_ROLES);
        return tx.execute(ctx, () -> {
            var replay = replay(ctx, key, "convention|" + in);
            if (replay != null) return repo.findConvention(ctx.tenantId(), replay.resultId()).orElseThrow();
            Instant now = now();
            int year = now.atZone(ZoneOffset.UTC).getYear();
            long seq = repo.nextSequence(ctx.tenantId(), "", "convention", year, 1);
            Convention c = valid(() -> new Convention(UUID.randomUUID().toString(), "CONV-CMR-" + year + "-" + String.format("%02d", seq), in.payerName(), in.payerType(), in.negotiatedDiscountPct(), in.defaultCoPayPct(),
                    in.annualCeilingPerBeneficiaryXaf(), in.channel(), in.paymentTermsDays(), in.validFrom(), in.validUntil(), in.status(), in.contactPerson(), in.contactPhone(), ctx.actorId(), now, 1));
            repo.insertConvention(ctx.tenantId(), c);
            events.publish(ctx, null, c.id(), "payer_convention", "revenue_cycle.convention.registered", "{\"conventionId\":\"" + c.id() + "\",\"code\":\"" + c.code() + "\"}");
            audit.record(ctx, null, "CREATE_PAYER_CONVENTION", c.id(), "Registered payer convention " + c.id());
            remember(ctx, key, "convention|" + in, c.id());
            return c;
        });
    }

    public Convention getConvention(TenantContext ctx, String id) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.findConvention(ctx.tenantId(), id).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "convention not found")));
    }

    public Page<Convention> conventions(TenantContext ctx, ConventionStatus status, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.conventions(ctx.tenantId(), status, cursor, bounded(limit)));
    }

    // ---- letters of guarantee ---------------------------------------------------------------------------------------------
    public Letter issueLetter(TenantContext ctx, LetterInput in, String key) {
        requireRole(ctx, WRITE_ROLES);
        return tx.execute(ctx, () -> {
            var replay = replay(ctx, key, "pec|" + in);
            if (replay != null) { var replayed = repo.findLetter(ctx.tenantId(), replay.resultId(), false).orElseThrow(); requireFacility(ctx, replayed.facilityId()); return replayed; }   // D521: replay re-checks facility access
            PatientSummary pt = patients.find(ctx, in.patientId()).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "patient not found"));
            Convention conv = repo.findConvention(ctx.tenantId(), in.conventionId()).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "convention not found"));
            int year = now().atZone(ZoneOffset.UTC).getYear();
            long seq = repo.nextSequence(ctx.tenantId(), "", "pec", year, com.opeshealth.platform.application.OperationalDefaultsPolicy.resolve(policies, ctx).params().pecSequenceStart());
            Letter l = valid(() -> new Letter(UUID.randomUUID().toString(), pt.facilityId(), "PEC-CM-" + year + "-" + seq, pt.id(), pt.fullName(), conv.id(), conv.payerName(), in.coveragePct(), in.ceilingAmountXaf(), 0,
                    in.coveredServices(), in.issuedAt(), in.expiresAt(), ctx.actorId(), blank(in.diagnosisCode()), LetterStatus.ACTIVE, blank(in.notes()), 1));
            repo.insertLetter(ctx.tenantId(), l);
            events.publish(ctx, l.facilityId(), l.id(), "letter_of_guarantee", "revenue_cycle.pec.issued", "{\"pecId\":\"" + l.id() + "\",\"number\":\"" + l.pecNumber() + "\",\"ceiling\":" + l.ceilingAmountXaf() + "}");
            audit.record(ctx, l.facilityId(), "ISSUE_PRISE_EN_CHARGE", l.id(), "Issued Prise en Charge " + l.id());
            remember(ctx, key, "pec|" + in, l.id());
            return l;
        });
    }

    public Letter getLetter(TenantContext ctx, String id) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> loadLetter(ctx, id, false));
    }

    public Page<Letter> letters(TenantContext ctx, String patientId, LetterStatus status, String cursor, int limit) {
        requireRole(ctx, READ_ROLES);
        return tx.execute(ctx, () -> repo.letters(ctx.tenantId(), patientId, status, ctx.allowedFacilityIds(), cursor, bounded(limit)));
    }

    public Letter consume(TenantContext ctx, String id, long amountXaf, String reference) {
        requireRole(ctx, WRITE_ROLES);
        return tx.execute(ctx, () -> {
            Letter before = loadLetter(ctx, id, true);
            Instant now = now();
            Letter after = valid(() -> before.consume(amountXaf, LocalDate.ofInstant(now, ZoneOffset.UTC)));
            if (!repo.saveLetter(ctx.tenantId(), before, after)) throw new RevenueException(Kind.VERSION_CONFLICT, "letter changed concurrently");
            repo.insertConsumption(ctx.tenantId(), id, before.facilityId(), amountXaf, blank(reference), ctx.actorId(), now);
            events.publish(ctx, before.facilityId(), id, "letter_of_guarantee", "revenue_cycle.pec.consumed", "{\"pecId\":\"" + id + "\",\"amount\":" + amountXaf + ",\"status\":\"" + after.status().db() + "\"}");
            return repo.findLetter(ctx.tenantId(), id, false).orElseThrow();
        });
    }

    // ---- cashier shifts ---------------------------------------------------------------------------------------------------
    public Shift openShift(TenantContext ctx, ShiftInput in, String key) {
        requireRole(ctx, SHIFT_WRITE_ROLES);
        if (in.facilityId() != null && !ctx.canAccessFacility(in.facilityId())) throw new RevenueException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
        return tx.execute(ctx, () -> {
            var replay = replay(ctx, key, "shift|" + in);
            if (replay != null) { var replayed = repo.findShift(ctx.tenantId(), replay.resultId(), false).orElseThrow(); requireFacility(ctx, replayed.facilityId()); return replayed; }   // D521: replay re-checks facility access
            if (repo.findOpenShiftOf(ctx.tenantId(), ctx.actorId(), false).isPresent()) throw new RevenueException(Kind.INVALID, "this cashier already has an open shift");
            Instant now = now();
            String day = now.atZone(ZoneOffset.UTC).toLocalDate().toString().replace("-", "");
            long seq = repo.nextSequence(ctx.tenantId(), in.facilityId() == null ? "" : in.facilityId(), "shift-" + day, 0, 1);
            Shift s = valid(() -> Shift.open(UUID.randomUUID().toString(), in.facilityId(), "CSH-" + day + "-" + String.format("%02d", seq), ctx.actorId(), in.cashierName(), in.deskName(), now, in.openingFloatXaf(), blank(in.notes())));
            repo.insertShift(ctx.tenantId(), s);
            events.publish(ctx, s.facilityId(), s.id(), "cashier_shift", "revenue_cycle.shift.opened", "{\"shiftId\":\"" + s.id() + "\",\"code\":\"" + s.shiftCode() + "\"}");
            audit.record(ctx, s.facilityId(), "OPEN_CASHIER_SHIFT", s.id(), "Opened cashier shift " + s.id());
            remember(ctx, key, "shift|" + in, s.id());
            return s;
        });
    }

    public Shift closeShift(TenantContext ctx, String id, long countedPhysicalCashXaf, String supervisorSignOff, String notes) {
        requireRole(ctx, SHIFT_WRITE_ROLES);
        return tx.execute(ctx, () -> {
            Shift before = loadShift(ctx, id, true);
            if (!ctx.roles().contains("admin") && !ctx.actorId().equals(before.cashierActor())) throw new RevenueException(Kind.FORBIDDEN, "a cashier closes only their own shift");
            Shift after = valid(() -> before.closed(countedPhysicalCashXaf, supervisorSignOff, notes, now()));
            if (!repo.saveShift(ctx.tenantId(), before, after)) throw new RevenueException(Kind.VERSION_CONFLICT, "shift changed concurrently");
            events.publish(ctx, before.facilityId(), id, "cashier_shift", "revenue_cycle.shift.closed", "{\"shiftId\":\"" + id + "\",\"variance\":" + after.varianceXaf() + ",\"status\":\"" + after.status().db() + "\"}");
            audit.record(ctx, before.facilityId(), "CLOSE_CASHIER_SHIFT", id, "Closed cashier shift " + id);
            return repo.findShift(ctx.tenantId(), id, false).orElseThrow();
        });
    }

    /** The caller's own open shift (the cashier's drawer), or NOT_FOUND when they have none. */
    public Shift currentShift(TenantContext ctx) {
        requireRole(ctx, OWN_SHIFT_ROLES);
        return tx.execute(ctx, () -> {
            Shift s = repo.findOpenShiftOf(ctx.tenantId(), ctx.actorId(), false).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "no open shift for this user"));
            requireFacility(ctx, s.facilityId());
            return s;
        });
    }

    /** One shift. {@code current} = the caller's own open shift (admin or cashier). A cashier (pharmacy audit) reads only their own shifts; the reconciliation readers read any. */
    public Shift getShift(TenantContext ctx, String id) {
        if (CURRENT.equals(id)) return currentShift(ctx);
        boolean reader = ctx.roles().stream().anyMatch(SHIFT_READ_ROLES::contains);
        if (!reader) requireRole(ctx, OWN_SHIFT_ROLES);
        return tx.execute(ctx, () -> {
            Shift s = loadShift(ctx, id, false);
            if (!reader && !ctx.actorId().equals(s.cashierActor())) throw new RevenueException(Kind.FORBIDDEN, "a cashier reads only their own shift");
            return s;
        });
    }

    public Page<Shift> shifts(TenantContext ctx, ShiftStatus status, String cursor, int limit) {
        requireRole(ctx, SHIFT_READ_ROLES);
        return tx.execute(ctx, () -> repo.shifts(ctx.tenantId(), status, ctx.allowedFacilityIds(), cursor, bounded(limit)));
    }

    // ---- helpers ----------------------------------------------------------------------------------------------------------
    private Letter loadLetter(TenantContext ctx, String id, boolean forUpdate) {
        Letter l = repo.findLetter(ctx.tenantId(), id, forUpdate).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "letter of guarantee not found"));
        requireFacility(ctx, l.facilityId());
        return l;
    }

    private Shift loadShift(TenantContext ctx, String id, boolean forUpdate) {
        Shift s = repo.findShift(ctx.tenantId(), id, forUpdate).orElseThrow(() -> new RevenueException(Kind.NOT_FOUND, "shift not found"));
        requireFacility(ctx, s.facilityId());
        return s;
    }

    private IdempotencyKeys.Prior replay(TenantContext ctx, String key, String material) {
        if (key == null || idempotency == null) return null;
        var prior = idempotency.find(ctx.tenantId(), key);
        if (prior.isEmpty()) return null;
        if (!prior.get().requestHash().equals(IdempotencyKeys.sha256(material))) throw new RevenueException(Kind.IDEMPOTENCY_CONFLICT, "Idempotency-Key reused with a different request");
        return prior.get();
    }

    private void remember(TenantContext ctx, String key, String material, String resultId) {
        if (key != null && idempotency != null) idempotency.remember(ctx.tenantId(), key, IdempotencyKeys.sha256(material), resultId);
    }

    private static <T> T valid(java.util.function.Supplier<T> s) {
        try {
            return s.get();
        } catch (CashValidationException e) {
            throw new RevenueException(Kind.INVALID, e.getMessage());
        }
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    private static int bounded(int l) { return Math.max(1, Math.min(l, 200)); }
    private Instant now() { return Instant.now(clock).truncatedTo(ChronoUnit.MICROS); }

    private static void requireFacility(TenantContext ctx, String facilityId) {
        if (!ctx.canAccessFacility(facilityId)) throw new RevenueException(Kind.FACILITY_FORBIDDEN, "facility not allowed");
    }

    private static void requireRole(TenantContext ctx, Set<String> allowed) {
        if (ctx.roles().stream().noneMatch(allowed::contains)) throw new RevenueException(Kind.FORBIDDEN, "role not permitted");
    }
}
