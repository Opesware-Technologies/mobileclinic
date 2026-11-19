package com.opeshealth.analytics_ai.application;

import com.opeshealth.analytics_ai.domain.ClinicalReports;
import com.opeshealth.analytics_ai.domain.ClinicalReports.Report;
import com.opeshealth.analytics_ai.domain.ClinicalReports.Row;
import com.opeshealth.analytics_ai.domain.ClinicalReports.Table;
import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Clinical and operational reports (read-only aggregates; no Idempotency-Key or If-Match applies). Order of checks: report role (403) before any
 * query value is parsed; a report without a data source is then a 409; then dates and facility (400/403). Counts that could identify patients are
 * suppressed below max(platform minimum 5, the clinic's configured minimum). Definitions are 'pending' verification (docs/CERTIFICATION_REGISTER.md).
 */
public class ClinicalReportsService {
    private final TenantScopedTransactions tx;
    private final ClinicalReportsReadModel model;
    private final Clock clock;

    public ClinicalReportsService(TenantScopedTransactions tx, ClinicalReportsReadModel model, Clock clock) { this.tx = tx; this.model = model; this.clock = clock; }

    /** The reports the caller may run (an empty list for a role that may run none is refused instead). */
    public List<Report> available(TenantContext ctx) {
        List<Report> mine = ClinicalReports.ALL.stream().filter(r -> r.allows(ctx.roles())).toList();
        if (mine.isEmpty()) throw new Failure(Kind.FORBIDDEN, "role not permitted");
        return mine;
    }

    /** Role gate for one report; call before parsing anything else. */
    public Report authorize(TenantContext ctx, String reportId) {
        Report r = ClinicalReports.find(reportId).orElseThrow(() -> new Failure(Kind.NOT_FOUND, "unknown report"));
        if (!r.allows(ctx.roles())) throw new Failure(Kind.FORBIDDEN, "role not permitted");
        return r;
    }

    public Table run(TenantContext ctx, String reportId, String fromText, String toText, String facilityId) {
        Report report = authorize(ctx, reportId);
        if (!report.dataSource()) throw new Failure(Kind.STATE_CONFLICT, "no data source: " + report.noDataSourceReason());
        LocalDate from = date(fromText, "from"), to = date(toText, "to");
        if (to.isBefore(from)) throw new Failure(Kind.INVALID, "to must not be before from");
        if (ChronoUnit.DAYS.between(from, to) + 1 > ClinicalReports.MAX_RANGE_DAYS) throw new Failure(Kind.INVALID, "the range may cover at most " + ClinicalReports.MAX_RANGE_DAYS + " days");
        Set<String> scope = ctx.allowedFacilityIds();
        String fid = facilityId == null || facilityId.isBlank() ? null : facilityId.trim();
        if (fid != null) {
            if (!ctx.canAccessFacility(fid)) throw new Failure(Kind.FACILITY_FORBIDDEN, "facility not allowed");
            scope = Set.of(fid);
        }
        Set<String> s = scope;
        LocalDate today = LocalDate.now(clock);
        return tx.execute(ctx, () -> {
            Integer configured = model.configuredMinCellSize(ctx.tenantId());
            int min = Math.max(ClinicalReports.PLATFORM_MIN_CELL_SIZE, configured == null ? 0 : configured);
            List<Map<String, Object>> raw = model.run(report.id(), ctx.tenantId(), s, from, to, today, ClinicalReports.MAX_ROWS + 1);
            boolean truncated = raw.size() > ClinicalReports.MAX_ROWS;
            List<Row> rows = new ArrayList<>();
            for (Map<String, Object> m : truncated ? raw.subList(0, ClinicalReports.MAX_ROWS) : raw) rows.add(ClinicalReports.suppress(report, m, min));
            return new Table(report, from.toString(), to.toString(), fid, min, rows, truncated, notes(report.id()));
        });
    }

    static List<String> notes(String id) {
        return switch (id) {
            case "opd-morbidity" -> List.of("The ICD-10 code is read from the start of the recorded primary diagnosis (e.g. 'B54 Malaria'); a diagnosis that does not start with a code is counted as UNCODED.");
            case "lab-turnaround" -> List.of("Orders requested in the range, cancelled orders excluded. Result time is the verified completion time; a separate release time is not recorded, so release equals result.");
            case "lab-critical-notification" -> List.of("Critical results completed in the range. 'Documented' means a notification call is recorded; no time threshold is applied (definition pending verification).");
            case "radiology-turnaround" -> List.of("Studies ordered in the range, rejected studies excluded; completion is the signed report time.");
            case "inpatient-census" -> List.of("Capacity and occupancy are the current bed state, not an average over the range. Admissions and discharges fall in the range; length of stay is for discharges in the range.",
                    "Deaths: admissions record no discharge outcome, so in-hospital deaths are not available (shown empty).");
            case "appointment-no-show" -> List.of("Appointments starting in the range. No-show rate = no-show / (checked in + no-show); requested, confirmed and rescheduled appointments are not in the denominator.");
            case "queue-waiting-time" -> List.of("Queue entries in the range; wait = entered to called, service = called to served.");
            case "stock-expiry" -> List.of("Lots with stock on hand whose expiry date falls in the range (pass an earlier 'from' to include lots already expired). Days to expiry are counted from today.");
            case "births-deaths" -> List.of("Counts of recorded forms by month of recording (neonatal birth notifications, live birth certificates, perinatal death notifications) and emergency visits with outcome 'death'. Forms are not de-duplicated per baby.");
            default -> List.of();
        };
    }

    private static LocalDate date(String v, String what) {
        if (v == null || v.isBlank()) throw new Failure(Kind.INVALID, what + " is required (YYYY-MM-DD)");
        try { return LocalDate.parse(v.trim()); } catch (DateTimeParseException e) { throw new Failure(Kind.INVALID, "invalid " + what); }
    }
}
