package com.opeshealth.revenue_cycle.infrastructure;

import com.opeshealth.revenue_cycle.application.FinanceReportsService.*;
import com.opeshealth.revenue_cycle.domain.FinanceStatements.Account;
import com.opeshealth.revenue_cycle.domain.FinanceStatements.OpenItem;
import com.opeshealth.revenue_cycle.domain.FinanceStatements.Posting;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;

/** Read-only report queries. Every statement is tenant-first (RLS is forced as well) and runs inside the caller's tenant transaction. Local dates use the report time zone. */
public class JdbcFinanceReportsRepository implements com.opeshealth.revenue_cycle.application.FinanceReportsService.Repository {
    private final JdbcTemplate jdbc;

    public JdbcFinanceReportsRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    /** Facility scope: organisation-wide rows (null facility) plus the actor's facilities; nothing extra for an all-facility actor. */
    private static String fac(String alias, Scope s, List<Object> args) {
        if (s.facilities() == null) return "";
        if (s.facilities().isEmpty()) return " AND " + alias + ".facility_id IS NULL";
        StringBuilder b = new StringBuilder(" AND (" + alias + ".facility_id IS NULL OR " + alias + ".facility_id IN (");
        int i = 0;
        for (String f : s.facilities()) { b.append(i++ == 0 ? "?" : ",?"); args.add(f); }
        return b.append("))").toString();
    }

    private static String day(String col) { return "(" + col + " AT TIME ZONE ?)::date"; }

    private static List<Object> args(Object... a) { return new ArrayList<>(List.of(a)); }

    @Override public List<OpenItem> openItems(Scope s, LocalDate asOf) {
        List<Object> a = args(s.zone().getId(), s.tenant(), s.zone().getId(), Date.valueOf(asOf));
        String sql = "SELECT i.id, " + day("i.issued_at") + " AS d, i.balance_due, i.insurance_policy_id, "
                + "(SELECT c.insurer_name FROM revenue_cycle.claim c WHERE c.tenant_id = i.tenant_id AND c.invoice_id = i.id AND c.fhir_status <> 'entered-in-error' ORDER BY c.created_at DESC, c.id DESC LIMIT 1) AS insurer "
                + "FROM revenue_cycle.invoice i WHERE i.tenant_id = ? AND i.status IN ('unpaid', 'partial') AND i.balance_due > 0 AND " + day("i.issued_at") + " <= ?" + fac("i", s, a);
        return jdbc.query(sql, (rs, n) -> {
            String insurer = rs.getString("insurer");
            String payer = insurer != null ? insurer : rs.getString("insurance_policy_id") == null ? "Self-pay" : "Insurance (no claim)";
            return new OpenItem(rs.getString("id"), payer, rs.getDate("d").toLocalDate(), rs.getLong("balance_due"));
        }, a.toArray());
    }

    @Override public List<CashRow> collections(Scope s, LocalDate from, LocalDate to) {
        List<Object> a = args(s.zone().getId(), s.tenant(), s.zone().getId(), Date.valueOf(from), Date.valueOf(to));
        String sql = "SELECT " + day("p.paid_at") + " AS d, p.method, count(*) AS n, sum(p.amount) AS amt FROM revenue_cycle.payment p WHERE p.tenant_id = ? AND "
                + day("p.paid_at") + " BETWEEN ? AND ?" + fac("p", s, a) + " GROUP BY 1, 2 ORDER BY 1, 2";
        return jdbc.query(sql, (rs, n) -> new CashRow(rs.getDate("d").toLocalDate(), rs.getString("method"), rs.getInt("n"), rs.getLong("amt")), a.toArray());
    }

    @Override public List<RefundDay> refunds(Scope s, LocalDate from, LocalDate to) {
        List<Object> a = args(s.zone().getId(), s.tenant(), s.zone().getId(), Date.valueOf(from), Date.valueOf(to));
        String sql = "SELECT " + day("r.decided_at") + " AS d, count(*) AS n, sum(r.amount) AS amt FROM revenue_cycle.refund r WHERE r.tenant_id = ? AND r.status = 'approved' AND "
                + day("r.decided_at") + " BETWEEN ? AND ?" + fac("r", s, a) + " GROUP BY 1 ORDER BY 1";
        return jdbc.query(sql, (rs, n) -> new RefundDay(rs.getDate("d").toLocalDate(), rs.getInt("n"), rs.getLong("amt")), a.toArray());
    }

    private static String shiftWhere(Scope s, LocalDate from, LocalDate to, String status, List<Object> a) {
        a.add(s.tenant()); a.add(s.zone().getId()); a.add(Date.valueOf(from)); a.add(Date.valueOf(to));
        String w = " WHERE h.tenant_id = ? AND " + day("h.opened_at") + " BETWEEN ? AND ?" + fac("h", s, a);
        if (status != null) { w += " AND h.status = ?"; a.add(status); }
        return w;
    }

    @Override public List<ShiftRow> shifts(Scope s, LocalDate from, LocalDate to, String status, Instant afterAt, String afterId, int limit) {
        List<Object> a = new ArrayList<>();
        String sql = "SELECT * FROM revenue_cycle.cashier_shift h" + shiftWhere(s, from, to, status, a);
        if (afterAt != null) { sql += " AND (h.opened_at, h.id) < (?, ?)"; a.add(Timestamp.from(afterAt)); a.add(afterId); }
        sql += " ORDER BY h.opened_at DESC, h.id DESC LIMIT ?";
        a.add(limit);
        return jdbc.query(sql, (rs, n) -> {
            Timestamp closed = rs.getTimestamp("closed_at");
            return new ShiftRow(rs.getString("id"), rs.getString("shift_code"), rs.getString("cashier_name"), rs.getString("desk_name"), rs.getTimestamp("opened_at").toInstant(),
                    closed == null ? null : closed.toInstant(), rs.getString("status"), rs.getLong("opening_float_xaf"), rs.getLong("cash_collected_xaf"), rs.getLong("mtn_momo_collected_xaf"),
                    rs.getLong("orange_money_collected_xaf"), rs.getLong("insurance_pec_vouchers_xaf"), rs.getLong("refunds_disbursed_xaf"), rs.getLong("expected_closing_cash_xaf"),
                    (Long) rs.getObject("counted_physical_cash_xaf", Long.class), (Long) rs.getObject("variance_xaf", Long.class), rs.getString("supervisor_sign_off"));
        }, a.toArray());
    }

    @Override public long[] shiftTotals(Scope s, LocalDate from, LocalDate to, String status) {
        List<Object> a = new ArrayList<>();
        String sql = "SELECT count(*), COALESCE(sum(h.expected_closing_cash_xaf), 0), COALESCE(sum(h.counted_physical_cash_xaf), 0), COALESCE(sum(h.variance_xaf), 0), "
                + "count(*) FILTER (WHERE h.variance_xaf <> 0), count(*) FILTER (WHERE h.status = 'open') FROM revenue_cycle.cashier_shift h" + shiftWhere(s, from, to, status, a);
        return jdbc.queryForObject(sql, (rs, n) -> new long[] {rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4), rs.getLong(5), rs.getLong(6)}, a.toArray());
    }

    /** Latest response per claim; denied = error outcome, or answered with nothing paid. */
    private static String claimsCte(Scope s, LocalDate from, LocalDate to, List<Object> a) {
        a.add(s.tenant()); a.add(s.zone().getId()); a.add(Date.valueOf(from)); a.add(Date.valueOf(to));
        return "WITH c AS (SELECT c.insurer_name, c.total_xaf, r.outcome, r.payment_xaf, r.disposition FROM revenue_cycle.claim c LEFT JOIN LATERAL ("
                + "SELECT x.outcome, x.payment_xaf, x.disposition FROM revenue_cycle.claim_response x WHERE x.tenant_id = c.tenant_id AND x.claim_id = c.id ORDER BY x.created_at DESC, x.id DESC LIMIT 1) r ON true "
                + "WHERE c.tenant_id = ? AND c.claim_use = 'claim' AND c.fhir_status NOT IN ('entered-in-error', 'draft') AND " + day("c.created_at") + " BETWEEN ? AND ?" + fac("c", s, a) + ") ";
    }

    @Override public List<DenialRow> denials(Scope s, LocalDate from, LocalDate to) {
        List<Object> a = new ArrayList<>();
        String ans = "outcome IN ('complete', 'partial', 'error')";
        String sql = claimsCte(s, from, to, a) + "SELECT insurer_name, count(*) AS claims, count(*) FILTER (WHERE " + ans + ") AS answered, "
                + "count(*) FILTER (WHERE outcome IN ('complete', 'partial') AND payment_xaf >= total_xaf AND total_xaf > 0) AS full_paid, "
                + "count(*) FILTER (WHERE outcome IN ('complete', 'partial') AND payment_xaf > 0 AND payment_xaf < total_xaf) AS part, "
                + "count(*) FILTER (WHERE outcome = 'error' OR (outcome IN ('complete', 'partial') AND payment_xaf = 0)) AS denied, "
                + "COALESCE(sum(total_xaf), 0) AS claimed, COALESCE(sum(payment_xaf) FILTER (WHERE " + ans + "), 0) AS paid, "
                + "COALESCE(sum(GREATEST(total_xaf - COALESCE(payment_xaf, 0), 0)) FILTER (WHERE " + ans + "), 0) AS shortfall FROM c GROUP BY insurer_name ORDER BY insurer_name";
        return jdbc.query(sql, (rs, n) -> new DenialRow(rs.getString(1), rs.getInt(2), rs.getInt(3), rs.getInt(4), rs.getInt(5), rs.getInt(6), rs.getLong(7), rs.getLong(8), rs.getLong(9)), a.toArray());
    }

    @Override public List<ReasonRow> denialReasons(Scope s, LocalDate from, LocalDate to) {
        List<Object> a = new ArrayList<>();
        String sql = claimsCte(s, from, to, a) + "SELECT COALESCE(NULLIF(btrim(disposition), ''), '(no reason given)') AS reason, count(*) FROM c "
                + "WHERE outcome = 'error' OR (outcome IN ('complete', 'partial') AND payment_xaf < total_xaf) GROUP BY 1 ORDER BY 2 DESC, 1 LIMIT 10";
        return jdbc.query(sql, (rs, n) -> new ReasonRow(rs.getString(1), rs.getInt(2)), a.toArray());
    }

    @Override public List<AdjustmentRow> adjustments(Scope s, LocalDate from, LocalDate to, String kind, Instant afterAt, String afterId, int limit) {
        List<Object> a = new ArrayList<>();
        String z = s.zone().getId();
        a.add(s.tenant());
        String d = "SELECT 'discount:' || i.id AS id, i.issued_at AS at, 'discount' AS kind, i.id AS invoice_id, i.invoice_number, i.discount AS amount, NULL::varchar AS reason, i.created_by_actor AS requested_by, NULL::varchar AS approved_by, i.status AS status "
                + "FROM revenue_cycle.invoice i WHERE i.tenant_id = ? AND i.discount > 0 AND i.status <> 'draft'" + fac("i", s, a);
        a.add(s.tenant());
        String o = "SELECT 'override:' || po.id, po.approved_at, 'price_override', i.id, i.invoice_number, GREATEST(COALESCE(po.listed_price, po.unit_price) - po.unit_price, 0) * COALESCE(l.quantity, 1), po.reason, NULL::varchar, po.approved_by, 'approved' "
                + "FROM revenue_cycle.price_override po JOIN revenue_cycle.invoice i ON i.tenant_id = po.tenant_id AND i.id = po.invoice_id "
                + "LEFT JOIN revenue_cycle.invoice_line l ON l.tenant_id = po.tenant_id AND l.invoice_id = po.invoice_id AND l.position = po.line_position WHERE po.tenant_id = ?" + fac("i", s, a);
        a.add(s.tenant());
        String c = "SELECT 'note:' || n.id, n.made_at, n.kind, i.id, i.invoice_number, n.amount_xaf, n.reason, n.maker, n.checker, n.status "
                + "FROM revenue_cycle.credit_note n JOIN revenue_cycle.invoice i ON i.tenant_id = n.tenant_id AND i.id = n.invoice_id WHERE n.tenant_id = ?" + fac("n", s, a);
        StringBuilder sql = new StringBuilder("SELECT * FROM (" + d + " UNION ALL " + o + " UNION ALL " + c + ") u WHERE (u.at AT TIME ZONE ?)::date BETWEEN ? AND ?");
        a.add(z); a.add(Date.valueOf(from)); a.add(Date.valueOf(to));
        if (kind != null) { sql.append(" AND u.kind = ?"); a.add(kind); }
        if (afterAt != null) { sql.append(" AND (u.at, u.id) < (?, ?)"); a.add(Timestamp.from(afterAt)); a.add(afterId); }
        sql.append(" ORDER BY u.at DESC, u.id DESC LIMIT ?");
        a.add(limit);
        return jdbc.query(sql.toString(), (rs, n) -> new AdjustmentRow(rs.getString("id"), rs.getTimestamp("at").toInstant(), rs.getString("kind"), rs.getString("invoice_id"), rs.getString("invoice_number"),
                rs.getLong("amount"), rs.getString("reason"), rs.getString("requested_by"), rs.getString("approved_by"), rs.getString("status")), a.toArray());
    }

    @Override public List<TaxRow> tax(Scope s, LocalDate from, LocalDate to) {
        List<Object> a = args(s.zone().getId(), s.tenant(), s.zone().getId(), Date.valueOf(from), Date.valueOf(to));
        String sql = "SELECT to_char((i.issued_at AT TIME ZONE ?), 'YYYY-MM') AS m, count(*), sum(i.subtotal), sum(i.discount), sum(i.tax), sum(i.total_amount) FROM revenue_cycle.invoice i "
                + "WHERE i.tenant_id = ? AND i.status NOT IN ('draft', 'void') AND " + day("i.issued_at") + " BETWEEN ? AND ?" + fac("i", s, a) + " GROUP BY 1 ORDER BY 1";
        return jdbc.query(sql, (rs, n) -> new TaxRow(rs.getString(1), rs.getInt(2), rs.getLong(3), rs.getLong(4), rs.getLong(5), rs.getLong(6)), a.toArray());
    }

    @Override public long creditNotes(Scope s, LocalDate from, LocalDate to) {
        List<Object> a = args(s.tenant(), s.zone().getId(), Date.valueOf(from), Date.valueOf(to));
        String sql = "SELECT COALESCE(sum(n.amount_xaf), 0) FROM revenue_cycle.credit_note n WHERE n.tenant_id = ? AND n.status = 'approved' AND " + day("n.decided_at") + " BETWEEN ? AND ?" + fac("n", s, a);
        Long v = jdbc.queryForObject(sql, Long.class, a.toArray());
        return v == null ? 0 : v;
    }

    @Override public List<Account> accounts(String tenant) {
        return jdbc.query("SELECT code, name, account_type FROM revenue_cycle.gl_account WHERE tenant_id = ? ORDER BY code", (rs, n) -> new Account(rs.getString(1), rs.getString(2), rs.getString(3)), tenant);
    }

    @Override public List<Posting> postings(String tenant, LocalDate to) {
        return jdbc.query("SELECT e.entry_date, l->>'accountCode', l->>'side', (l->>'amount')::bigint FROM revenue_cycle.gl_entry e, jsonb_array_elements(e.lines) l "
                + "WHERE e.tenant_id = ? AND e.status = 'approved' AND e.entry_date <= ?", (rs, n) -> new Posting(rs.getDate(1).toLocalDate(), rs.getString(2), rs.getString(3), rs.getLong(4)), tenant, Date.valueOf(to));
    }
}
