package com.opeshealth.revenue_cycle.application;

import com.opeshealth.platform.application.TenantScopedTransactions;
import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.revenue_cycle.application.RevenueException.Kind;
import com.opeshealth.revenue_cycle.domain.FinanceStatements;
import com.opeshealth.revenue_cycle.domain.FinanceStatements.*;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;

/**
 * Read-only finance reports (AR ageing, daily cash, cashier shift reconciliation, claims denials, discounts/waivers/write-offs, tax summary, trial balance,
 * profit and loss, balance sheet). Role first; every query runs inside the tenant transaction (forced RLS) and is tenant-first; facility-scoped actors see only
 * their facilities plus organisation-wide rows. Whole XAF, never floating point. No accountant role exists (D105), so read = admin | saas_admin, as the ledger.
 * Not built (no data model): budget vs actual (no budget lines exist) and P&amp;L by cost centre (the ledger has no cost centres).
 */
public class FinanceReportsService {
    public static final Set<String> READ_ROLES = Set.of("admin", "saas_admin", "accountant");
    public static final int MAX_RANGE_DAYS = 400;

    /** Facility scope: null = all facilities of the tenant. */
    public record Scope(String tenant, Set<String> facilities, ZoneId zone) {}
    public record CashRow(LocalDate day, String method, int payments, long amount) {}
    public record RefundDay(LocalDate day, int refunds, long amount) {}
    public record DailyCash(LocalDate from, LocalDate to, List<CashRow> collections, List<RefundDay> refunds, long totalCollected, long totalRefunded, long net) {}
    public record ShiftRow(String id, String shiftCode, String cashierName, String deskName, Instant openedAt, Instant closedAt, String status, long openingFloat, long cashCollected,
                           long mtnMomo, long orangeMoney, long insuranceVouchers, long refunds, long expectedCash, Long countedCash, Long variance, String supervisorSignOff) {}
    public record ShiftPage(List<ShiftRow> items, String nextCursor, int shifts, long totalExpected, long totalCounted, long totalVariance, int withVariance, int open) {}
    public record DenialRow(String insurer, int claims, int answered, int paidInFull, int partial, int denied, long claimed, long paid, long shortfall) {}
    public record ReasonRow(String reason, int claims) {}
    public record Denials(LocalDate from, LocalDate to, List<DenialRow> byInsurer, DenialRow total, List<ReasonRow> topReasons) {}
    public record AdjustmentRow(String id, Instant at, String kind, String invoiceId, String invoiceNumber, long amount, String reason, String requestedBy, String approvedBy, String status) {}
    public record AdjustmentPage(List<AdjustmentRow> items, String nextCursor) {}
    public record TaxRow(String month, int invoices, long subtotal, long discount, long tax, long total) {}
    public record TaxSummary(LocalDate from, LocalDate to, List<TaxRow> months, TaxRow total, long creditNotesApproved) {}

    public interface Repository {
        List<OpenItem> openItems(Scope s, LocalDate asOf);
        List<CashRow> collections(Scope s, LocalDate from, LocalDate to);
        List<RefundDay> refunds(Scope s, LocalDate from, LocalDate to);
        List<ShiftRow> shifts(Scope s, LocalDate from, LocalDate to, String status, Instant afterAt, String afterId, int limit);
        long[] shiftTotals(Scope s, LocalDate from, LocalDate to, String status);
        List<DenialRow> denials(Scope s, LocalDate from, LocalDate to);
        List<ReasonRow> denialReasons(Scope s, LocalDate from, LocalDate to);
        List<AdjustmentRow> adjustments(Scope s, LocalDate from, LocalDate to, String kind, Instant afterAt, String afterId, int limit);
        List<TaxRow> tax(Scope s, LocalDate from, LocalDate to);
        long creditNotes(Scope s, LocalDate from, LocalDate to);
        List<Account> accounts(String tenant);
        List<Posting> postings(String tenant, LocalDate to);
    }

    private final TenantScopedTransactions tx;
    private final Repository repo;

    public FinanceReportsService(TenantScopedTransactions tx, Repository repo) { this.tx = tx; this.repo = repo; }

    public static void requireRole(TenantContext ctx) {
        if (ctx.roles().stream().noneMatch(READ_ROLES::contains)) throw new RevenueException(Kind.FORBIDDEN, "role not permitted");
    }

    static Scope scope(TenantContext ctx, ZoneId zone) {
        Set<String> f = ctx.allowedFacilityIds().contains(TenantContext.ALL_FACILITIES) ? null : ctx.allowedFacilityIds();
        return new Scope(ctx.tenantId(), f, zone);
    }

    static void range(LocalDate from, LocalDate to) {
        if (from.isAfter(to)) throw new RevenueException(Kind.INVALID, "from must not be after to");
        if (ChronoUnit.DAYS.between(from, to) > MAX_RANGE_DAYS) throw new RevenueException(Kind.INVALID, "the date range is limited to " + MAX_RANGE_DAYS + " days");
    }

    public Ageing ageing(TenantContext ctx, LocalDate asOf, ZoneId zone) {
        requireRole(ctx);
        return tx.execute(ctx, () -> FinanceStatements.ageing(asOf, repo.openItems(scope(ctx, zone), asOf)));
    }

    public DailyCash dailyCash(TenantContext ctx, LocalDate from, LocalDate to, ZoneId zone) {
        requireRole(ctx);
        range(from, to);
        return tx.execute(ctx, () -> {
            var c = repo.collections(scope(ctx, zone), from, to);
            var r = repo.refunds(scope(ctx, zone), from, to);
            long tc = 0, tr = 0;
            for (var x : c) tc = Math.addExact(tc, x.amount());
            for (var x : r) tr = Math.addExact(tr, x.amount());
            return new DailyCash(from, to, c, r, tc, tr, Math.subtractExact(tc, tr));
        });
    }

    public ShiftPage shifts(TenantContext ctx, LocalDate from, LocalDate to, String status, String cursor, int limit, ZoneId zone) {
        requireRole(ctx);
        range(from, to);
        if (status != null && !Set.of("open", "closed_balanced", "closed_variance").contains(status)) throw new RevenueException(Kind.INVALID, "invalid status");
        Object[] cur = cursor(cursor);
        return tx.execute(ctx, () -> {
            var rows = repo.shifts(scope(ctx, zone), from, to, status, (Instant) cur[0], (String) cur[1], limit + 1);
            boolean more = rows.size() > limit;
            var items = more ? rows.subList(0, limit) : rows;
            long[] t = repo.shiftTotals(scope(ctx, zone), from, to, status);
            var last = items.isEmpty() ? null : items.get(items.size() - 1);
            return new ShiftPage(items, more ? last.openedAt() + "|" + last.id() : null, (int) t[0], t[1], t[2], t[3], (int) t[4], (int) t[5]);
        });
    }

    public Denials denials(TenantContext ctx, LocalDate from, LocalDate to, ZoneId zone) {
        requireRole(ctx);
        range(from, to);
        return tx.execute(ctx, () -> {
            var rows = repo.denials(scope(ctx, zone), from, to);
            int c = 0, a = 0, f = 0, p = 0, d = 0; long cl = 0, pd = 0, sh = 0;
            for (var r : rows) { c += r.claims(); a += r.answered(); f += r.paidInFull(); p += r.partial(); d += r.denied(); cl = Math.addExact(cl, r.claimed()); pd = Math.addExact(pd, r.paid()); sh = Math.addExact(sh, r.shortfall()); }
            return new Denials(from, to, rows, new DenialRow("ALL", c, a, f, p, d, cl, pd, sh), repo.denialReasons(scope(ctx, zone), from, to));
        });
    }

    public AdjustmentPage adjustments(TenantContext ctx, LocalDate from, LocalDate to, String kind, String cursor, int limit, ZoneId zone) {
        requireRole(ctx);
        range(from, to);
        if (kind != null && !Set.of("discount", "price_override", "credit", "void").contains(kind)) throw new RevenueException(Kind.INVALID, "invalid kind");
        Object[] cur = cursor(cursor);
        return tx.execute(ctx, () -> {
            var rows = repo.adjustments(scope(ctx, zone), from, to, kind, (Instant) cur[0], (String) cur[1], limit + 1);
            boolean more = rows.size() > limit;
            var items = more ? rows.subList(0, limit) : rows;
            var last = items.isEmpty() ? null : items.get(items.size() - 1);
            return new AdjustmentPage(items, more ? last.at() + "|" + last.id() : null);
        });
    }

    public TaxSummary tax(TenantContext ctx, LocalDate from, LocalDate to, ZoneId zone) {
        requireRole(ctx);
        range(from, to);
        return tx.execute(ctx, () -> {
            var rows = repo.tax(scope(ctx, zone), from, to);
            int n = 0; long s = 0, d = 0, t = 0, tt = 0;
            for (var r : rows) { n += r.invoices(); s = Math.addExact(s, r.subtotal()); d = Math.addExact(d, r.discount()); t = Math.addExact(t, r.tax()); tt = Math.addExact(tt, r.total()); }
            return new TaxSummary(from, to, rows, new TaxRow("ALL", n, s, d, t, tt), repo.creditNotes(scope(ctx, zone), from, to));
        });
    }

    public TrialBalance trialBalance(TenantContext ctx, LocalDate asOf) {
        requireRole(ctx);
        return tx.execute(ctx, () -> FinanceStatements.trialBalance(asOf, repo.accounts(ctx.tenantId()), repo.postings(ctx.tenantId(), asOf)));
    }

    public ProfitLoss profitLoss(TenantContext ctx, LocalDate from, LocalDate to) {
        requireRole(ctx);
        range(from, to);
        return tx.execute(ctx, () -> FinanceStatements.profitLoss(from, to, repo.accounts(ctx.tenantId()), repo.postings(ctx.tenantId(), to)));
    }

    public BalanceSheet balanceSheet(TenantContext ctx, LocalDate asOf) {
        requireRole(ctx);
        return tx.execute(ctx, () -> FinanceStatements.balanceSheet(asOf, repo.accounts(ctx.tenantId()), repo.postings(ctx.tenantId(), asOf)));
    }

    private static Object[] cursor(String c) {
        if (c == null || c.isBlank()) return new Object[] {null, null};
        int bar = c.indexOf('|');
        if (bar < 0) throw new RevenueException(Kind.INVALID, "invalid cursor");
        try { return new Object[] {Instant.parse(c.substring(0, bar)), c.substring(bar + 1)}; }
        catch (java.time.format.DateTimeParseException e) { throw new RevenueException(Kind.INVALID, "invalid cursor"); }
    }
}
