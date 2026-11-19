package com.opeshealth.workforce.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.workforce.application.PayrollSummaryService;
import com.opeshealth.workforce.application.WorkforceException;
import com.opeshealth.workforce.application.WorkforceException.Kind;
import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/** Payroll summary by month and status (flag api.workforce). Role first, then parameters. format=csv answers text/csv. */
@RestController
@RequestMapping("/api/v1/workforce/payroll-summary")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class PayrollSummaryController extends WorkforceApi {
    private final PayrollSummaryService service;

    public PayrollSummaryController(PayrollSummaryService service, TenantFeatureFlags flags) { super(flags); this.service = service; }

    @GetMapping
    public ResponseEntity<Object> summary(@RequestParam(required = false) String fromMonth, @RequestParam(required = false) String toMonth, @RequestParam(required = false) String format,
                                          @RequestParam(required = false) String groupBy) {
        var ctx = gate();
        PayrollSummaryService.requireRole(ctx);
        if (format != null && !format.equals("json") && !format.equals("csv")) throw new WorkforceException(Kind.INVALID, "format must be json or csv");
        if (groupBy != null && !groupBy.equals("status") && !groupBy.equals("costCentre")) throw new WorkforceException(Kind.INVALID, "groupBy must be status or costCentre");
        boolean byCostCentre = "costCentre".equals(groupBy);
        String now = java.time.YearMonth.now(java.time.ZoneId.of("Africa/Douala")).toString();
        var r = service.summary(ctx, fromMonth == null ? now : fromMonth, toMonth == null ? (fromMonth == null ? now : fromMonth) : toMonth, byCostCentre);
        if (!"csv".equals(format)) return ResponseEntity.ok(r);
        StringBuilder b = new StringBuilder("periodMonth,status,costCentre,payslips,grossXaf,employeeDeductionsXaf,employerCnpsXaf,netPayableXaf,dipeDeclared\r\n");
        List<PayrollSummaryService.Row> rows = new ArrayList<>(r.rows());
        rows.add(r.total());
        for (var x : rows) b.append(String.join(",", x.periodMonth(), x.status(), x.costCentre() == null ? "" : x.costCentre(), "" + x.payslips(), "" + x.gross(), "" + x.employeeDeductions(), "" + x.employerCnps(), "" + x.netPayable(), "" + x.dipeDeclared())).append("\r\n");
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("text/csv")).header("Content-Disposition", "attachment; filename=\"payroll-summary.csv\"").body(b.toString());
    }
}
