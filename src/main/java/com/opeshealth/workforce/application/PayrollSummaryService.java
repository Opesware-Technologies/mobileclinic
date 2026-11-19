package com.opeshealth.workforce.application;

import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.workforce.application.WorkforceException.Kind;
import java.util.List;
import java.util.Set;

/**
 * Payroll summary per month and payslip status (read-only): totals of what the payroll rule already computed; nothing is recalculated here. Whole XAF.
 * Roles: admin, hr_payroll and the read-only accountant (finance posts the payroll journal from these totals). Totals only, never an individual's amounts or identifiers (minimum
 * necessary). {@code byCostCentre} adds the employee's department as the cost centre (the payroll journal by cost centre). Facility-scoped actors see their facilities only.
 */
public class PayrollSummaryService {
    public static final Set<String> ROLES = Set.of("admin", "hr_payroll", "accountant");

    public record Row(String periodMonth, String status, String costCentre, int payslips, long gross, long employeeDeductions, long employerCnps, long netPayable, int dipeDeclared) {}
    public record Summary(String fromMonth, String toMonth, List<Row> rows, Row total) {}

    public interface Repository { List<Row> summary(String tenant, Set<String> facilities, String fromMonth, String toMonth, boolean byCostCentre); }

    private final TenantScopedTransactions tx;
    private final Repository repo;

    public PayrollSummaryService(TenantScopedTransactions tx, Repository repo) { this.tx = tx; this.repo = repo; }

    public static void requireRole(TenantContext ctx) {
        if (ctx.roles().stream().noneMatch(ROLES::contains)) throw new WorkforceException(Kind.FORBIDDEN, "role not permitted");
    }

    public Summary summary(TenantContext ctx, String fromMonth, String toMonth) { return summary(ctx, fromMonth, toMonth, false); }

    public Summary summary(TenantContext ctx, String fromMonth, String toMonth, boolean byCostCentre) {
        requireRole(ctx);
        for (String m : new String[] {fromMonth, toMonth}) if (m == null || !m.matches("^[0-9]{4}-(0[1-9]|1[0-2])$")) throw new WorkforceException(Kind.INVALID, "months must be YYYY-MM");
        if (fromMonth.compareTo(toMonth) > 0) throw new WorkforceException(Kind.INVALID, "fromMonth must not be after toMonth");
        Set<String> f = ctx.allowedFacilityIds().contains(TenantContext.ALL_FACILITIES) ? null : ctx.allowedFacilityIds();
        return tx.execute(ctx, () -> {
            var rows = repo.summary(ctx.tenantId(), f, fromMonth, toMonth, byCostCentre);
            int n = 0, d = 0; long g = 0, ed = 0, ec = 0, net = 0;
            for (var r : rows) { n += r.payslips(); d += r.dipeDeclared(); g = Math.addExact(g, r.gross()); ed = Math.addExact(ed, r.employeeDeductions()); ec = Math.addExact(ec, r.employerCnps()); net = Math.addExact(net, r.netPayable()); }
            return new Summary(fromMonth, toMonth, rows, new Row("ALL", "all", null, n, g, ed, ec, net, d));
        });
    }
}
