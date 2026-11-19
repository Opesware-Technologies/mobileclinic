package com.opeshealth.revenue_cycle.domain;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Pure finance report arithmetic (no I/O): accounts-receivable ageing and the three ledger statements built from POSTED general-ledger lines.
 * Money is whole XAF in {@code long} (XAF has no minor unit in use), summed with overflow checks; never floating point.
 * Normal balances: asset and expense are debit-normal; liability, equity and revenue are credit-normal. Nothing here is accounting advice:
 * the chart of accounts is clinic-entered and these functions only add up what was posted.
 */
public final class FinanceStatements {
    private FinanceStatements() {}

    public static final List<String> BUCKETS = List.of("0-30", "31-60", "61-90", "91-120", "120+");

    /** Bucket index for an invoice of the given age in days (age counted from the invoice date to the as-of date; a future-dated invoice counts as 0). */
    public static int bucket(long days) {
        if (days <= 30) return 0;
        if (days <= 60) return 1;
        if (days <= 90) return 2;
        if (days <= 120) return 3;
        return 4;
    }

    public record OpenItem(String invoiceId, String payer, LocalDate invoiceDate, long balance) {}
    public record AgeingRow(String payer, List<Long> buckets, long total, int invoices) {}
    public record Ageing(LocalDate asOf, AgeingRow total, List<AgeingRow> byPayer) {}

    public static Ageing ageing(LocalDate asOf, List<OpenItem> items) {
        Map<String, long[]> by = new TreeMap<>();
        Map<String, Integer> counts = new TreeMap<>();
        long[] all = new long[5];
        int n = 0;
        for (OpenItem i : items) {
            if (i.balance() <= 0) continue;
            int b = bucket(ChronoUnit.DAYS.between(i.invoiceDate(), asOf));
            long[] row = by.computeIfAbsent(i.payer(), k -> new long[5]);
            row[b] = Math.addExact(row[b], i.balance());
            all[b] = Math.addExact(all[b], i.balance());
            counts.merge(i.payer(), 1, Integer::sum);
            n++;
        }
        List<AgeingRow> rows = new ArrayList<>();
        by.forEach((p, r) -> rows.add(row(p, r, counts.get(p))));
        return new Ageing(asOf, row("ALL", all, n), rows);
    }

    private static AgeingRow row(String payer, long[] r, int n) {
        long t = 0;
        List<Long> l = new ArrayList<>();
        for (long v : r) { l.add(v); t = Math.addExact(t, v); }
        return new AgeingRow(payer, l, t, n);
    }

    public record Account(String code, String name, String type) {}
    /** One posted ledger line. */
    public record Posting(LocalDate date, String accountCode, String side, long amount) {}
    public record TbRow(String code, String name, String type, long debit, long credit, long balanceDebit, long balanceCredit) {}
    public record TrialBalance(LocalDate asOf, List<TbRow> rows, long totalDebit, long totalCredit, boolean balanced) {}
    public record AmountRow(String code, String name, long amount) {}
    public record ProfitLoss(LocalDate from, LocalDate to, List<AmountRow> revenue, long totalRevenue, List<AmountRow> expenses, long totalExpenses, long netResult) {}
    public record BalanceSheet(LocalDate asOf, List<AmountRow> assets, long totalAssets, List<AmountRow> liabilities, long totalLiabilities, List<AmountRow> equity, long totalEquity,
                               long currentEarnings, long totalLiabilitiesAndEquity, boolean balanced) {}

    private static Map<String, long[]> sums(List<Account> accounts, List<Posting> postings, LocalDate from, LocalDate to) {
        Map<String, long[]> m = new TreeMap<>();
        for (Account a : accounts) m.put(a.code(), new long[2]);
        for (Posting p : postings) {
            if ((from != null && p.date().isBefore(from)) || p.date().isAfter(to)) continue;
            long[] s = m.computeIfAbsent(p.accountCode(), k -> new long[2]);
            int i = "debit".equals(p.side()) ? 0 : 1;
            s[i] = Math.addExact(s[i], p.amount());
        }
        return m;
    }

    private static boolean debitNormal(String type) { return "asset".equals(type) || "expense".equals(type); }

    public static TrialBalance trialBalance(LocalDate asOf, List<Account> accounts, List<Posting> postings) {
        Map<String, long[]> s = sums(accounts, postings, null, asOf);
        List<TbRow> rows = new ArrayList<>();
        long td = 0, tc = 0;
        for (Account a : accounts) {
            long[] v = s.get(a.code());
            if (v[0] == 0 && v[1] == 0) continue;
            long net = Math.subtractExact(v[0], v[1]);
            long bd = net > 0 ? net : 0, bc = net < 0 ? -net : 0;
            td = Math.addExact(td, bd); tc = Math.addExact(tc, bc);
            rows.add(new TbRow(a.code(), a.name(), a.type(), v[0], v[1], bd, bc));
        }
        return new TrialBalance(asOf, rows, td, tc, td == tc);
    }

    public static ProfitLoss profitLoss(LocalDate from, LocalDate to, List<Account> accounts, List<Posting> postings) {
        Map<String, long[]> s = sums(accounts, postings, from, to);
        List<AmountRow> rev = new ArrayList<>(), exp = new ArrayList<>();
        long tr = 0, te = 0;
        for (Account a : accounts) {
            long[] v = s.get(a.code());
            if (v[0] == 0 && v[1] == 0) continue;
            if ("revenue".equals(a.type())) { long x = Math.subtractExact(v[1], v[0]); rev.add(new AmountRow(a.code(), a.name(), x)); tr = Math.addExact(tr, x); }
            else if ("expense".equals(a.type())) { long x = Math.subtractExact(v[0], v[1]); exp.add(new AmountRow(a.code(), a.name(), x)); te = Math.addExact(te, x); }
        }
        return new ProfitLoss(from, to, rev, tr, exp, te, Math.subtractExact(tr, te));
    }

    public static BalanceSheet balanceSheet(LocalDate asOf, List<Account> accounts, List<Posting> postings) {
        Map<String, long[]> s = sums(accounts, postings, null, asOf);
        List<AmountRow> as = new ArrayList<>(), li = new ArrayList<>(), eq = new ArrayList<>();
        long ta = 0, tl = 0, te = 0, earn = 0;
        for (Account a : accounts) {
            long[] v = s.get(a.code());
            if (v[0] == 0 && v[1] == 0) continue;
            long x = debitNormal(a.type()) ? Math.subtractExact(v[0], v[1]) : Math.subtractExact(v[1], v[0]);
            switch (a.type()) {
                case "asset" -> { as.add(new AmountRow(a.code(), a.name(), x)); ta = Math.addExact(ta, x); }
                case "liability" -> { li.add(new AmountRow(a.code(), a.name(), x)); tl = Math.addExact(tl, x); }
                case "equity" -> { eq.add(new AmountRow(a.code(), a.name(), x)); te = Math.addExact(te, x); }
                case "revenue" -> earn = Math.addExact(earn, x);
                default -> earn = Math.subtractExact(earn, x);
            }
        }
        long rhs = Math.addExact(Math.addExact(tl, te), earn);
        return new BalanceSheet(asOf, as, ta, li, tl, eq, te, earn, rhs, ta == rhs);
    }

    /** RFC 4180 cell; free text that a spreadsheet would run as a formula (= + - @, tab, CR) is prefixed with a quote. Numbers are written as is. */
    public static String csvCell(Object v) {
        if (v == null) return "";
        if (v instanceof Number || v instanceof Boolean) return v.toString();
        String s = v.toString();
        if (!s.isEmpty() && "=+-@\t\r".indexOf(s.charAt(0)) >= 0) s = "'" + s;
        if (s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r") || s.startsWith("'")) s = "\"" + s.replace("\"", "\"\"") + "\"";
        return s;
    }

    public static String csv(List<String> header, List<List<Object>> rows) {
        StringBuilder b = new StringBuilder();
        b.append(String.join(",", header.stream().map(FinanceStatements::csvCell).toList())).append("\r\n");
        for (List<Object> r : rows) b.append(String.join(",", r.stream().map(FinanceStatements::csvCell).toList())).append("\r\n");
        return b.toString();
    }
}
