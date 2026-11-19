package com.opeshealth.analytics_ai.api;

import com.opeshealth.analytics_ai.application.ClinicalReportsService;
import com.opeshealth.analytics_ai.domain.ClinicalReports;
import com.opeshealth.analytics_ai.domain.ClinicalReports.Column;
import com.opeshealth.analytics_ai.domain.ClinicalReports.Param;
import com.opeshealth.analytics_ai.domain.ClinicalReports.Report;
import com.opeshealth.analytics_ai.domain.ClinicalReports.Table;
import com.opeshealth.platform.application.TenantContextHolder;
import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
import com.opeshealth.platform.application.forms.FormRegister.Failure.Kind;
import com.opeshealth.platform.domain.TenantContext;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Clinical and operational reports (flag api.analytics_bi, default OFF => 404). Read-only aggregates; JSON or CSV (format=csv). The report's role is
 * checked before any query value is parsed; a report without a data source answers 409 with the reason.
 */
@RestController
@RequestMapping("/api/v1/clinical-reports")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class ClinicalReportsController {
    public static final String FLAG = "api.analytics_bi";

    public record ParamView(String name, String type, boolean required, String descriptionEn, String descriptionFr) {}
    public record ColumnView(String key, String labelEn, String labelFr, boolean suppressible) {}
    public record ReportView(String id, String titleEn, String titleFr, Set<String> roles, List<ParamView> parameters, List<ColumnView> columns, boolean dataSource, String noDataSourceReason) {}
    public record CatalogueView(int minCellSizeFloor, int maxRows, int maxRangeDays, List<ReportView> reports) {}
    public record RowView(Map<String, Object> values, List<String> suppressed) {}
    public record ResultView(String reportId, String titleEn, String titleFr, String from, String to, String facilityId, int minCellSize, List<ColumnView> columns, List<RowView> rows, boolean truncated, List<String> notes) {}

    private final ClinicalReportsService service;
    private final TenantFeatureFlags flags;

    public ClinicalReportsController(ClinicalReportsService service, TenantFeatureFlags flags) { this.service = service; this.flags = flags; }

    private TenantContext gate() {
        TenantContext ctx = TenantContextHolder.require();
        if (!flags.isEnabled(ctx, FLAG)) throw new Failure(Kind.NOT_FOUND, "module API not enabled for this tenant");
        return ctx;
    }

    static ColumnView view(Column c) { return new ColumnView(c.key(), c.labelEn(), c.labelFr(), c.patientCount()); }
    static ReportView view(Report r) {
        return new ReportView(r.id(), r.titleEn(), r.titleFr(), new java.util.TreeSet<>(r.roles()), r.params().stream().map((Param p) -> new ParamView(p.name(), p.type(), p.required(), p.descriptionEn(), p.descriptionFr())).toList(),
                r.columns().stream().map(ClinicalReportsController::view).toList(), r.dataSource(), r.noDataSourceReason());
    }

    @GetMapping
    public CatalogueView catalogue() {
        return new CatalogueView(ClinicalReports.PLATFORM_MIN_CELL_SIZE, ClinicalReports.MAX_ROWS, ClinicalReports.MAX_RANGE_DAYS, service.available(gate()).stream().map(ClinicalReportsController::view).toList());
    }

    @GetMapping({"/opd-morbidity", "/lab-turnaround", "/lab-critical-notification", "/radiology-turnaround", "/inpatient-census", "/appointment-no-show", "/queue-waiting-time",
            "/stock-expiry", "/births-deaths", "/ed-door-to-doctor", "/theatre-utilisation", "/controlled-substance-register", "/stock-valuation", "/stock-abc-ven", "/immunisation-coverage"})
    public ResponseEntity<?> run(HttpServletRequest request, @RequestParam(required = false) String from, @RequestParam(required = false) String to,
                                 @RequestParam(required = false) String facilityId, @RequestParam(required = false) String format, @RequestParam(required = false) String lang) {
        TenantContext ctx = gate();
        String uri = request.getRequestURI();
        String id = uri.substring(uri.lastIndexOf('/') + 1);
        service.authorize(ctx, id);   // role first: a refused role never sees 400 or 409
        Table t = service.run(ctx, id, from, to, facilityId);
        if (format != null && !format.isBlank()) {
            if (!format.equals("csv") && !format.equals("json")) throw new Failure(Kind.INVALID, "format must be json or csv");
            if (format.equals("csv")) {
                return ResponseEntity.ok().contentType(new MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8))
                        .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + id + "_" + t.from() + "_" + t.to() + ".csv\"")
                        .body(ClinicalReports.csv(t, "fr".equals(lang)));
            }
        }
        return ResponseEntity.ok(new ResultView(id, t.report().titleEn(), t.report().titleFr(), t.from(), t.to(), t.facilityId(), t.minCellSize(),
                t.report().columns().stream().map(ClinicalReportsController::view).toList(), t.rows().stream().map(r -> new RowView(r.values(), r.suppressed())).toList(), t.truncated(), t.notes()));
    }
}
