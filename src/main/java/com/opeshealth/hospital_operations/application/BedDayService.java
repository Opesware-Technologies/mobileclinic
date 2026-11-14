package com.opeshealth.hospital_operations.application;

import com.opeshealth.hospital_operations.domain.Workflow;
import com.opeshealth.hospital_operations.domain.Workflow.Stay;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

/**
 * Nightly bed-day charge (D374): for every admission, each night slept is charged ONCE to the patient's open invoice at the clinic's configured bed tariff (catalogue item of kind
 * {@code bed} whose code or name is the ward category, e.g. {@code icu}; no such item => a flagged UNPRICED line, never a guessed price). Idempotent per admission per night: the night is
 * recorded in {@code bed_day_charge} (primary key) in the same transaction as the charge, which also carries a unique source key in revenue_cycle. The job can run any number of times a day;
 * a missed run is caught up on the next one (up to {@code maxNightsPerRun} per stay per run).
 */
public class BedDayService {
    public static final int MAX_NIGHTS_PER_RUN = 62;

    private final TenantScopedTransactions tx;
    private final WorkflowRepository repo;
    private final ChargePort charges;
    private final Clock clock;
    private final ZoneId zone;
    private com.opeshealth.platform.application.AuditRecorder audit = com.opeshealth.platform.application.AuditRecorder.NONE;

    public BedDayService(TenantScopedTransactions tx, WorkflowRepository repo, ChargePort charges, Clock clock, ZoneId zone) { this.tx = tx; this.repo = repo; this.charges = charges; this.clock = clock; this.zone = zone; }

    public BedDayService withAudit(com.opeshealth.platform.application.AuditRecorder audit) { this.audit = java.util.Objects.requireNonNull(audit, "audit"); return this; }

    /** @return the number of bed-day charges posted by this run. */
    public int run(TenantContext ctx, int stayLimit) {
        if (!ctx.hasRole(WorkflowConsumer.SYSTEM_ROLE)) throw new OperationsException(OperationsException.Kind.FORBIDDEN, "the bed-day job runs as the system identity");
        LocalDate today = LocalDate.now(clock.withZone(zone));
        List<Stay> due = tx.execute(ctx, () -> repo.staysWithNightsDue(ctx.tenantId(), today, Math.max(1, stayLimit)));
        int posted = 0;
        for (Stay s : due) posted += tx.execute(ctx, () -> chargeStay(ctx, s.admissionId(), today));
        return posted;
    }

    private int chargeStay(TenantContext ctx, String admissionId, LocalDate today) {
        Stay s = repo.findStay(ctx.tenantId(), admissionId, true).orElse(null);
        if (s == null) return 0;
        List<LocalDate> nights = Workflow.nightsDue(s.admitDate(), s.dischargeDate(), s.nextNight(), today, MAX_NIGHTS_PER_RUN);
        int n = 0;
        for (LocalDate night : nights) {
            if (!repo.recordBedDay(ctx.tenantId(), admissionId, night, Instant.now(clock))) continue;   // already charged: replay-safe
            String ward = s.wardCategory().isBlank() ? "bed" : s.wardCategory();
            charges.post(ctx, new ChargePort.Charge(s.patientId(), ChargePort.Kind.BED, s.wardCategory().isBlank() ? List.of("bed") : List.of(s.wardCategory()), "Inpatient bed-day " + night + " (" + ward + ")", 1, "bedday:" + admissionId + ":" + night));
            n++;
        }
        if (!nights.isEmpty()) repo.advanceNextNight(ctx.tenantId(), admissionId, nights.get(nights.size() - 1).plusDays(1));
        if (n > 0) audit.record(ctx, s.facilityId(), "CREATE_INVOICE", admissionId, "Posted " + n + " bed-day charge(s) for admission " + admissionId);
        return n;
    }
}
