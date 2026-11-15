package com.opeshealth.revenue_cycle.infrastructure;

import com.opeshealth.platform.domain.TenantContext;
import com.opeshealth.revenue_cycle.application.RevenueRepository;
import com.opeshealth.revenue_cycle.domain.Billing.*;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcRevenueRepository implements RevenueRepository {
    private final JdbcTemplate jdbc;

    public JdbcRevenueRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Timestamp ts(Instant i) { return Timestamp.from(i); }

    private static void scope(StringBuilder sql, List<Object> args, Set<String> scope) {
        if (scope.contains(TenantContext.ALL_FACILITIES)) return;
        if (scope.isEmpty()) { sql.append(" and facility_id is null"); return; }
        sql.append(" and (facility_id is null or facility_id in (").append(String.join(",", Collections.nCopies(scope.size(), "?"))).append("))");
        args.addAll(scope);
    }

    private static String cursorOf(Instant at, String id) { return Base64.getUrlEncoder().withoutPadding().encodeToString((at + "|" + id).getBytes()); }

    private static void keyset(StringBuilder sql, List<Object> args, String cursor, String col) {
        if (cursor == null || cursor.isBlank()) return;
        String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
        sql.append(" and (").append(col).append(", id) < (?, ?)");
        args.add(Timestamp.from(Instant.parse(c[0])));
        args.add(c[1]);
    }

    @Override
    public long nextSequence(String t, String facilityId, String name, int year, long start) {
        Long used = jdbc.queryForObject("insert into revenue_cycle.sequence_counter (tenant_id, facility_id, name, year, next_value) values (?,?,?,?,?) "
                + "on conflict (tenant_id, facility_id, name, year) do update set next_value = revenue_cycle.sequence_counter.next_value + 1 returning next_value - 1",
                Long.class, t, facilityId == null ? "" : facilityId, name, year, start + 1);
        return used;
    }

    @Override
    public void ensureSequenceAtLeast(String t, String facilityId, String name, int year, long nextValue) {
        jdbc.update("insert into revenue_cycle.sequence_counter (tenant_id, facility_id, name, year, next_value) values (?,?,?,?,?) "
                + "on conflict (tenant_id, facility_id, name, year) do update set next_value = greatest(revenue_cycle.sequence_counter.next_value, excluded.next_value)",
                t, facilityId == null ? "" : facilityId, name, year, nextValue);
    }

    @Override
    public boolean invoiceNumberTaken(String t, String facilityId, String number) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from revenue_cycle.invoice where tenant_id = ? and coalesce(facility_id, '') = ? and invoice_number = ?)", Boolean.class, t, facilityId == null ? "" : facilityId, number));
    }

    @Override
    public boolean paymentNumberTaken(String t, String facilityId, String number) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from revenue_cycle.payment where tenant_id = ? and coalesce(facility_id, '') = ? and payment_number = ?)", Boolean.class, t, facilityId == null ? "" : facilityId, number));
    }

    private static final String INV = "id, facility_id, invoice_number, patient_id, patient_name, issued_at, due_date, status, subtotal, tax, discount, total_amount, balance_due, insurance_policy_id, created_by_actor, version";

    private Invoice invoice(ResultSet rs, String t) throws SQLException {
        String id = rs.getString("id");
        List<Line> lines = jdbc.query("select description, quantity, unit_price, category, unpriced, tariff_code, source_key from revenue_cycle.invoice_line where tenant_id = ? and invoice_id = ? order by position",
                (r, i) -> new Line(r.getString(1), r.getInt(2), r.getLong(3), Category.fromDb(r.getString(4)), r.getBoolean(5), r.getString(6), r.getString(7)), t, id);
        return new Invoice(id, rs.getString("facility_id"), rs.getString("invoice_number"), rs.getString("patient_id"), rs.getString("patient_name"), rs.getTimestamp("issued_at").toInstant(),
                rs.getDate("due_date").toLocalDate(), Status.fromDb(rs.getString("status")), lines, rs.getLong("subtotal"), rs.getLong("tax"), rs.getLong("discount"), rs.getLong("total_amount"),
                rs.getLong("balance_due"), rs.getString("insurance_policy_id"), rs.getString("created_by_actor"), rs.getLong("version"));
    }

    @Override
    public void insertInvoice(String t, Invoice i) {
        jdbc.update("insert into revenue_cycle.invoice (tenant_id, id, facility_id, invoice_number, patient_id, patient_name, issued_at, due_date, status, subtotal, tax, discount, total_amount, balance_due, insurance_policy_id, created_by_actor, version) "
                        + "values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)", t, i.id(), i.facilityId(), i.invoiceNumber(), i.patientId(), i.patientName(), ts(i.issuedAt()), java.sql.Date.valueOf(i.dueDate()), i.status().db(), i.subtotal(), i.tax(),
                i.discount(), i.totalAmount(), i.balanceDue(), i.insurancePolicyId(), i.createdByActor(), i.version());
        for (int p = 0; p < i.lines().size(); p++) {
            Line l = i.lines().get(p);
            insertLine(t, i, p, l);
        }
        // an invoice that is created already paid or void is finalised on the spot: the database builds its pricing snapshot (trigger invoice_snapshot_guard)
        if (i.status() == Status.PAID || i.status() == Status.VOID) jdbc.update("update revenue_cycle.invoice set version = version where tenant_id = ? and id = ?", t, i.id());
    }

    @Override
    public void insertLineTariffRef(String t, String invoiceId, int position, String tariffId, long tariffVersion, String approvalId, long standardPriceXaf, boolean taxExempt) {
        jdbc.update("insert into revenue_cycle.invoice_line_tariff_ref (tenant_id, invoice_id, position, tariff_id, tariff_version, approval_id, standard_price_xaf, tax_exempt) values (?,?,?,?,?,?,?,?)",
                t, invoiceId, position, tariffId, tariffVersion, approvalId, standardPriceXaf, taxExempt);
    }

    private void insertLine(String t, Invoice i, int position, Line l) {
        jdbc.update("insert into revenue_cycle.invoice_line (tenant_id, invoice_id, position, facility_id, description, quantity, unit_price, total, category, unpriced, tariff_code, source_key) values (?,?,?,?,?,?,?,?,?,?,?,?)",
                t, i.id(), position, i.facilityId(), l.description(), l.quantity(), l.unitPrice(), l.total(), l.category().db(), l.unpriced(), l.tariffCode(), l.sourceKey());
    }

    @Override
    public Optional<Invoice> findOpenInvoice(String t, String patientId, String facilityId, boolean forUpdate) {
        return jdbc.query("select " + INV + " from revenue_cycle.invoice where tenant_id = ? and patient_id = ? and coalesce(facility_id, '') = ? and status in ('draft', 'unpaid', 'partial') order by issued_at desc, id desc limit 1"
                + (forUpdate ? " for update" : ""), (rs, n) -> invoice(rs, t), t, patientId, facilityId == null ? "" : facilityId).stream().findFirst();
    }

    @Override
    public boolean appendLine(String t, Invoice before, Invoice after) {
        if (jdbc.update("update revenue_cycle.invoice set subtotal = ?, total_amount = ?, balance_due = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?",
                after.subtotal(), after.totalAmount(), after.balanceDue(), t, after.id(), before.version()) == 0) return false;
        insertLine(t, after, before.lines().size(), after.lines().get(after.lines().size() - 1));
        return true;
    }

    @Override
    public boolean priceLine(String t, Invoice before, Invoice after, int position, String actor, java.time.Instant at) {
        if (jdbc.update("update revenue_cycle.invoice set subtotal = ?, total_amount = ?, balance_due = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?",
                after.subtotal(), after.totalAmount(), after.balanceDue(), t, after.id(), before.version()) == 0) return false;
        Line l = after.lines().get(position);
        if (jdbc.update("update revenue_cycle.invoice_line set unit_price = ?, total = ?, unpriced = false where tenant_id = ? and invoice_id = ? and position = ? and unpriced", l.unitPrice(), l.total(), t, after.id(), position) != 1) return false;
        jdbc.update("insert into revenue_cycle.invoice_line_pricing (tenant_id, invoice_id, position, facility_id, unit_price_xaf, priced_by_actor, priced_at) values (?,?,?,?,?,?,?)",
                t, after.id(), position, after.facilityId(), l.unitPrice(), actor, ts(at));
        return true;
    }

    @Override
    public Optional<Long> linePricedAt(String t, String invoiceId, int position) {
        return jdbc.query("select unit_price_xaf from revenue_cycle.invoice_line_pricing where tenant_id = ? and invoice_id = ? and position = ?", (rs, n) -> rs.getLong(1), t, invoiceId, position).stream().findFirst();
    }

    @Override
    public boolean chargePosted(String t, String sourceKey) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from revenue_cycle.charge_posting where tenant_id = ? and source_key = ?)", Boolean.class, t, sourceKey));
    }

    @Override
    public void insertChargePosting(String t, String sourceKey, String facilityId, String patientId, String invoiceId, int position, String kind, boolean unpriced, java.time.Instant at) {
        jdbc.update("insert into revenue_cycle.charge_posting (tenant_id, source_key, facility_id, patient_id, invoice_id, line_position, kind, unpriced, posted_at) values (?,?,?,?,?,?,?,?,?)",
                t, sourceKey, facilityId, patientId, invoiceId, position, kind, unpriced, ts(at));
    }

    @Override
    public Optional<Invoice> findInvoice(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + INV + " from revenue_cycle.invoice where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), (rs, n) -> invoice(rs, t), t, id).stream().findFirst();
    }

    @Override
    public boolean saveInvoice(String t, Invoice before, Invoice a) {
        return jdbc.update("update revenue_cycle.invoice set status = ?, balance_due = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?", a.status().db(), a.balanceDue(), t, a.id(), before.version()) > 0;
    }

    @Override
    public Page<Invoice> invoices(String t, String patientId, Status status, Set<String> facilityScope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + INV + " from revenue_cycle.invoice where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (patientId != null) { sql.append(" and patient_id = ?"); args.add(patientId); }
        if (status != null) { sql.append(" and status = ?"); args.add(status.db()); }
        scope(sql, args, facilityScope);
        keyset(sql, args, cursor, "issued_at");
        sql.append(" order by issued_at desc, id desc limit ?");
        args.add(limit + 1);
        List<Invoice> rows = new ArrayList<>(jdbc.query(sql.toString(), (rs, n) -> invoice(rs, t), args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            Invoice last = rows.get(rows.size() - 1);
            next = cursorOf(last.issuedAt(), last.id());
        }
        return new Page<>(rows, next);
    }

    private static final String PAY = "id, facility_id, payment_number, invoice_id, amount, method, provider, reference, paid_at, recorded_by_actor, shift_id";

    private static Payment pay(ResultSet rs, int n) throws SQLException {
        return new Payment(rs.getString("id"), rs.getString("facility_id"), rs.getString("payment_number"), rs.getString("invoice_id"), rs.getLong("amount"), Method.fromDb(rs.getString("method")),
                rs.getString("provider"), rs.getString("reference"), rs.getTimestamp("paid_at").toInstant(), rs.getString("recorded_by_actor"), rs.getString("shift_id"));
    }

    @Override
    public void insertPayment(String t, Payment p) {
        jdbc.update("insert into revenue_cycle.payment (tenant_id, id, facility_id, payment_number, invoice_id, amount, method, provider, reference, paid_at, recorded_by_actor, shift_id) values (?,?,?,?,?,?,?,?,?,?,?,?)",
                t, p.id(), p.facilityId(), p.paymentNumber(), p.invoiceId(), p.amount(), p.method().db(), p.provider(), p.reference(), ts(p.paidAt()), p.recordedByActor(), p.shiftId());
    }

    @Override
    public Optional<Payment> findPayment(String t, String id) {
        return jdbc.query("select " + PAY + " from revenue_cycle.payment where tenant_id = ? and id = ?", JdbcRevenueRepository::pay, t, id).stream().findFirst();
    }

    @Override
    public Page<Payment> payments(String t, String invoiceId, Set<String> facilityScope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + PAY + " from revenue_cycle.payment where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (invoiceId != null) { sql.append(" and invoice_id = ?"); args.add(invoiceId); }
        scope(sql, args, facilityScope);
        keyset(sql, args, cursor, "paid_at");
        sql.append(" order by paid_at desc, id desc limit ?");
        args.add(limit + 1);
        List<Payment> rows = new ArrayList<>(jdbc.query(sql.toString(), JdbcRevenueRepository::pay, args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            Payment last = rows.get(rows.size() - 1);
            next = cursorOf(last.paidAt(), last.id());
        }
        return new Page<>(rows, next);
    }

    @Override
    public Optional<Reconciliation> findReconciliation(String t, String paymentId) {
        return jdbc.query("select payment_id, status, statement_reference, note, reconciled_at, reconciled_by from revenue_cycle.payment_reconciliation where tenant_id = ? and payment_id = ? order by reconciled_at desc, id desc limit 1",
                (rs, n) -> new Reconciliation(rs.getString("payment_id"), rs.getString("status"), rs.getString("statement_reference"), rs.getString("note"), rs.getTimestamp("reconciled_at").toInstant(), rs.getString("reconciled_by")), t, paymentId).stream().findFirst();
    }

    @Override
    public void saveReconciliation(String t, String paymentId, String facilityId, Reconciliation r) {
        jdbc.update("insert into revenue_cycle.payment_reconciliation (tenant_id, id, facility_id, payment_id, status, statement_reference, note, reconciled_at, reconciled_by) values (?,?,?,?,?,?,?,?,?)",
                t, java.util.UUID.randomUUID().toString(), facilityId, paymentId, r.status(), r.statementReference(), r.note(), ts(r.reconciledAt()), r.reconciledBy());
    }

    @Override
    public boolean referenceUsed(String t, Method method, String provider, String reference) {
        Integer n = jdbc.queryForObject("select count(*) from revenue_cycle.payment where tenant_id = ? and method = ? and coalesce(provider, '') = ? and reference = ?", Integer.class, t, method.db(), provider == null ? "" : provider, reference);
        return n != null && n > 0;
    }
}
