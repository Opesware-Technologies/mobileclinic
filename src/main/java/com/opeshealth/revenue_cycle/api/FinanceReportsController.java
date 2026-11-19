package com.opeshealth.revenue_cycle.api;

import com.opeshealth.platform.application.TenantFeatureFlags;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.revenue_cycle.application.FinanceReportsService;
import com.opeshealth.revenue_cycle.application.RevenueException;
import com.opeshealth.revenue_cycle.application.RevenueException.Kind;
import com.opeshealth.revenue_cycle.domain.FinanceStatements;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

/**
 * Finance reports (flag api.revenue_cycle, default OFF => 404). Read-only. The role is checked BEFORE any query parameter is parsed. format=csv answers RFC 4180 text/csv
 * (formula-injection safe). Dates are local dates in {@code tz} (default Africa/Douala, the clinics' zone). Whole XAF.
 */
@RestController
@RequestMapping("/api/v1/revenue-cycle/reports")
@ConditionalOnProperty(name = "opes.api.v1.enabled", havingValue = "true")
public class FinanceReportsController extends RevenueApi {
    static final String DEFAULT_TZ = "Africa/Douala";
    private final FinanceReportsService service;

    public FinanceReportsController(FinanceReportsService service, TenantFeatureFlags flags) { super(flags); this.service = service; }

    private TenantContext roleGate() { TenantContext ctx = gate(); FinanceReportsService.requireRole(ctx); return ctx; }

    private static ZoneId zone(String tz) {
        try { return ZoneId.of(tz == null || tz.isBlank() ? DEFAULT_TZ : tz); } catch (java.time.DateTimeException e) { throw new RevenueException(Kind.INVALID, "invalid tz"); }
    }

    private static LocalDate today(ZoneId z) { return LocalDate.now(z); }
    private static LocalDate or(String v, String what, LocalDate dflt) { LocalDate d = date(v, what); return d == null ? dflt : d; }

    private static boolean csv(String format) {
        if (format == null || format.equals("json")) return false;
        if (format.equals("csv")) return true;
        throw new RevenueException(Kind.INVALID, "format must be json or csv");
    }

    private static ResponseEntity<Object> out(boolean csv, String name, Object json, List<String> header, java.util.function.Supplier<List<List<Object>>> rows) {
        if (!csv) return ResponseEntity.ok(json);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("text/csv")).header("Content-Disposition", "attachment; filename=\"" + name + ".csv\"")
                .body(FinanceStatements.csv(header, rows.get()));
    }

    @GetMapping("/ar-ageing")
    public ResponseEntity<Object> ageing(@RequestParam(required = false) String asOf, @RequestParam(required = false) String tz, @RequestParam(required = false) String format) {
        var ctx = roleGate();
        ZoneId z = zone(tz);
        boolean c = csv(format);
        var r = service.ageing(ctx, or(asOf, "asOf", today(z)), z);
        List<String> h = new ArrayList<>(List.of("payer", "invoices"));
        h.addAll(FinanceStatements.BUCKETS);
        h.add("total");
        return out(c, "ar-ageing", r, h, () -> {
            List<List<Object>> rows = new ArrayList<>();
            for (var x : r.byPayer()) rows.add(ageRow(x));
            rows.add(ageRow(r.total()));
            return rows;
        });
    }

    private static List<Object> ageRow(FinanceStatements.AgeingRow x) {
        List<Object> l = new ArrayList<>(List.of(x.payer(), x.invoices()));
        l.addAll(x.buckets());
        l.add(x.total());
        return l;
    }

    @GetMapping("/daily-cash")
    public ResponseEntity<Object> dailyCash(@RequestParam(required = false) String from, @RequestParam(required = false) String to, @RequestParam(required = false) String tz, @RequestParam(required = false) String format) {
        var ctx = roleGate();
        ZoneId z = zone(tz);
        boolean c = csv(format);
        LocalDate t = or(to, "to", today(z));
        var r = service.dailyCash(ctx, or(from, "from", t.minusDays(30)), t, z);
        return out(c, "daily-cash", r, List.of("day", "kind", "method", "count", "amountXaf"), () -> {
            List<List<Object>> rows = new ArrayList<>();
            for (var x : r.collections()) rows.add(List.of(x.day().toString(), "collection", x.method(), x.payments(), x.amount()));
            for (var x : r.refunds()) rows.add(List.of(x.day().toString(), "refund", "", x.refunds(), -x.amount()));
            return rows;
        });
    }

    @GetMapping("/cashier-shifts")
    public ResponseEntity<Object> shifts(@RequestParam(required = false) String from, @RequestParam(required = false) String to, @RequestParam(required = false) String status, @RequestParam(required = false) String cursor,
                                         @RequestParam(defaultValue = "50") int limit, @RequestParam(required = false) String tz, @RequestParam(required = false) String format) {
        var ctx = roleGate();
        ZoneId z = zone(tz);
        boolean c = csv(format);
        LocalDate t = or(to, "to", today(z));
        var r = service.shifts(ctx, or(from, "from", t.minusDays(30)), t, status, cursor, c ? 200 : bounded(limit), z);
        return out(c, "cashier-shifts", r, List.of("shiftCode", "cashier", "desk", "openedAt", "closedAt", "status", "openingFloatXaf", "cashCollectedXaf", "mtnMomoXaf", "orangeMoneyXaf",
                "insuranceVouchersXaf", "refundsXaf", "expectedCashXaf", "countedCashXaf", "varianceXaf", "supervisorSignOff"), () -> r.items().stream().map(x -> java.util.Arrays.<Object>asList(x.shiftCode(), x.cashierName(), x.deskName(),
                x.openedAt().toString(), x.closedAt() == null ? null : x.closedAt().toString(), x.status(), x.openingFloat(), x.cashCollected(), x.mtnMomo(), x.orangeMoney(), x.insuranceVouchers(), x.refunds(),
                x.expectedCash(), x.countedCash(), x.variance(), x.supervisorSignOff())).toList());
    }

    @GetMapping("/claims-denials")
    public ResponseEntity<Object> denials(@RequestParam(required = false) String from, @RequestParam(required = false) String to, @RequestParam(required = false) String tz, @RequestParam(required = false) String format) {
        var ctx = roleGate();
        ZoneId z = zone(tz);
        boolean c = csv(format);
        LocalDate t = or(to, "to", today(z));
        var r = service.denials(ctx, or(from, "from", t.minusDays(90)), t, z);
        return out(c, "claims-denials", r, List.of("insurer", "claims", "answered", "paidInFull", "partial", "denied", "claimedXaf", "paidXaf", "shortfallXaf"), () -> {
            List<List<Object>> rows = new ArrayList<>();
            for (var x : r.byInsurer()) rows.add(List.of(x.insurer(), x.claims(), x.answered(), x.paidInFull(), x.partial(), x.denied(), x.claimed(), x.paid(), x.shortfall()));
            var x = r.total();
            rows.add(List.of(x.insurer(), x.claims(), x.answered(), x.paidInFull(), x.partial(), x.denied(), x.claimed(), x.paid(), x.shortfall()));
            return rows;
        });
    }

    @GetMapping("/adjustments")
    public ResponseEntity<Object> adjustments(@RequestParam(required = false) String from, @RequestParam(required = false) String to, @RequestParam(required = false) String kind, @RequestParam(required = false) String cursor,
                                              @RequestParam(defaultValue = "50") int limit, @RequestParam(required = false) String tz, @RequestParam(required = false) String format) {
        var ctx = roleGate();
        ZoneId z = zone(tz);
        boolean c = csv(format);
        LocalDate t = or(to, "to", today(z));
        var r = service.adjustments(ctx, or(from, "from", t.minusDays(30)), t, kind, cursor, c ? 200 : bounded(limit), z);
        return out(c, "adjustments", r, List.of("at", "kind", "invoiceNumber", "amountXaf", "reason", "requestedBy", "approvedBy", "status"), () -> r.items().stream().map(x -> java.util.Arrays.<Object>asList(
                x.at().toString(), x.kind(), x.invoiceNumber(), x.amount(), x.reason(), x.requestedBy(), x.approvedBy(), x.status())).toList());
    }

    @GetMapping("/tax-summary")
    public ResponseEntity<Object> tax(@RequestParam(required = false) String from, @RequestParam(required = false) String to, @RequestParam(required = false) String tz, @RequestParam(required = false) String format) {
        var ctx = roleGate();
        ZoneId z = zone(tz);
        boolean c = csv(format);
        LocalDate t = or(to, "to", today(z));
        var r = service.tax(ctx, or(from, "from", t.withDayOfMonth(1)), t, z);
        return out(c, "tax-summary", r, List.of("month", "invoices", "subtotalXaf", "discountXaf", "taxXaf", "totalXaf"), () -> {
            List<List<Object>> rows = new ArrayList<>();
            for (var x : r.months()) rows.add(List.of(x.month(), x.invoices(), x.subtotal(), x.discount(), x.tax(), x.total()));
            var x = r.total();
            rows.add(List.of(x.month(), x.invoices(), x.subtotal(), x.discount(), x.tax(), x.total()));
            return rows;
        });
    }

    @GetMapping("/trial-balance")
    public ResponseEntity<Object> trialBalance(@RequestParam(required = false) String asOf, @RequestParam(required = false) String format) {
        var ctx = roleGate();
        boolean c = csv(format);
        var r = service.trialBalance(ctx, or(asOf, "asOf", today(zone(null))));
        return out(c, "trial-balance", r, List.of("code", "name", "type", "debitXaf", "creditXaf", "balanceDebitXaf", "balanceCreditXaf"), () -> {
            List<List<Object>> rows = new ArrayList<>();
            for (var x : r.rows()) rows.add(List.of(x.code(), x.name(), x.type(), x.debit(), x.credit(), x.balanceDebit(), x.balanceCredit()));
            rows.add(List.of("TOTAL", "", "", "", "", r.totalDebit(), r.totalCredit()));
            return rows;
        });
    }

    @GetMapping("/profit-loss")
    public ResponseEntity<Object> profitLoss(@RequestParam(required = false) String from, @RequestParam(required = false) String to, @RequestParam(required = false) String format) {
        var ctx = roleGate();
        boolean c = csv(format);
        LocalDate t = or(to, "to", today(zone(null)));
        var r = service.profitLoss(ctx, or(from, "from", t.withDayOfYear(1)), t);
        return out(c, "profit-loss", r, List.of("section", "code", "name", "amountXaf"), () -> {
            List<List<Object>> rows = new ArrayList<>();
            for (var x : r.revenue()) rows.add(List.of("revenue", x.code(), x.name(), x.amount()));
            rows.add(List.of("revenue", "TOTAL", "", r.totalRevenue()));
            for (var x : r.expenses()) rows.add(List.of("expense", x.code(), x.name(), x.amount()));
            rows.add(List.of("expense", "TOTAL", "", r.totalExpenses()));
            rows.add(List.of("result", "NET", "", r.netResult()));
            return rows;
        });
    }

    @GetMapping("/balance-sheet")
    public ResponseEntity<Object> balanceSheet(@RequestParam(required = false) String asOf, @RequestParam(required = false) String format) {
        var ctx = roleGate();
        boolean c = csv(format);
        var r = service.balanceSheet(ctx, or(asOf, "asOf", today(zone(null))));
        return out(c, "balance-sheet", r, List.of("section", "code", "name", "amountXaf"), () -> {
            List<List<Object>> rows = new ArrayList<>();
            for (var x : r.assets()) rows.add(List.of("asset", x.code(), x.name(), x.amount()));
            rows.add(List.of("asset", "TOTAL", "", r.totalAssets()));
            for (var x : r.liabilities()) rows.add(List.of("liability", x.code(), x.name(), x.amount()));
            for (var x : r.equity()) rows.add(List.of("equity", x.code(), x.name(), x.amount()));
            rows.add(List.of("equity", "CURRENT-EARNINGS", "", r.currentEarnings()));
            rows.add(List.of("liability+equity", "TOTAL", "", r.totalLiabilitiesAndEquity()));
            return rows;
        });
    }
}
