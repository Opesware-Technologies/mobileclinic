package com.opeshealth.revenue_cycle.infrastructure;

import com.opeshealth.revenue_cycle.application.RevenueException;
import com.opeshealth.revenue_cycle.application.BillingPortalService.Invoice;
import com.opeshealth.revenue_cycle.application.BillingPortalService.Payment;
import com.opeshealth.revenue_cycle.application.BillingPortalService.Page;
import com.opeshealth.revenue_cycle.application.BillingPortalService.InvoiceDetail;
import com.opeshealth.revenue_cycle.application.BillingPortalService.InvoiceLine;
import com.opeshealth.revenue_cycle.application.BillingPortalService.Reads;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.function.Function;
import org.springframework.jdbc.core.JdbcTemplate;

/** JdbcTemplate adapter for the portal reads (tenant + patient filtered explicitly, under RLS). */
public class JdbcBillingPortalReads implements Reads {
    private final JdbcTemplate jdbc;

    public JdbcBillingPortalReads(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public Page<Invoice> invoices(String t, String patientId, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select id, facility_id, invoice_number, issued_at, due_date, status, subtotal, tax, discount, total_amount, balance_due from revenue_cycle.invoice where tenant_id = ? and patient_id = ? and status <> 'draft'");
        List<Object> args = new ArrayList<>(List.of(t, patientId));
        keyset(sql, args, cursor, "issued_at", "id");
        sql.append(" order by issued_at desc, id desc limit ?");
        args.add(limit + 1);
        List<Invoice> rows = jdbc.query(sql.toString(), (rs, i) -> new Invoice(rs.getString("id"), rs.getString("facility_id"), rs.getString("invoice_number"), inst(rs, "issued_at"), rs.getString("due_date"), rs.getString("status"), rs.getLong("subtotal"), rs.getLong("tax"), rs.getLong("discount"), rs.getLong("total_amount"), rs.getLong("balance_due")), args.toArray());
        
        return page(rows, limit, r -> cursor(r.issuedAt(), r.id()));
    }

    @Override
    public Page<Payment> payments(String t, String patientId, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select p.id, p.invoice_id, i.invoice_number, p.payment_number, p.amount, p.method, p.provider, p.paid_at from revenue_cycle.payment p join revenue_cycle.invoice i on i.tenant_id = p.tenant_id and i.id = p.invoice_id where p.tenant_id = ? and i.patient_id = ?");
        List<Object> args = new ArrayList<>(List.of(t, patientId));
        keyset(sql, args, cursor, "p.paid_at", "p.id");
        sql.append(" order by p.paid_at desc, p.id desc limit ?");
        args.add(limit + 1);
        List<Payment> rows = jdbc.query(sql.toString(), (rs, i) -> new Payment(rs.getString("id"), rs.getString("invoice_id"), rs.getString("invoice_number"), rs.getString("payment_number"), rs.getLong("amount"), rs.getString("method"), rs.getString("provider"), inst(rs, "paid_at")), args.toArray());
        
        return page(rows, limit, r -> cursor(r.paidAt(), r.id()));
    }

    @Override
    public java.util.Optional<InvoiceDetail> invoiceDetail(String t, String patientId, String invoiceId) {
        var inv = jdbc.query("select id, facility_id, invoice_number, issued_at, due_date, status, subtotal, tax, discount, total_amount, balance_due from revenue_cycle.invoice where tenant_id = ? and patient_id = ? and id = ? and status <> 'draft'",
                (rs, i) -> new Invoice(rs.getString("id"), rs.getString("facility_id"), rs.getString("invoice_number"), inst(rs, "issued_at"), rs.getString("due_date"), rs.getString("status"), rs.getLong("subtotal"), rs.getLong("tax"),
                        rs.getLong("discount"), rs.getLong("total_amount"), rs.getLong("balance_due")), t, patientId, invoiceId).stream().findFirst();
        return inv.map(i -> InvoiceDetail.of(i,
                jdbc.query("select position, description, quantity, unit_price, total, category from revenue_cycle.invoice_line where tenant_id = ? and invoice_id = ? order by position",
                        (rs, n) -> new InvoiceLine(rs.getInt("position"), rs.getString("description"), rs.getInt("quantity"), rs.getLong("unit_price"), rs.getLong("total"), rs.getString("category")), t, i.id()),
                jdbc.query("select id, invoice_id, payment_number, amount, method, provider, paid_at from revenue_cycle.payment where tenant_id = ? and invoice_id = ? order by paid_at, id",
                        (rs, n) -> new Payment(rs.getString("id"), rs.getString("invoice_id"), i.invoiceNumber(), rs.getString("payment_number"), rs.getLong("amount"), rs.getString("method"), rs.getString("provider"), inst(rs, "paid_at")), t, i.id())));
    }

    static Instant inst(ResultSet rs, String c) throws SQLException { Timestamp ts = rs.getTimestamp(c); return ts == null ? null : ts.toInstant(); }

    static void keyset(StringBuilder sql, List<Object> args, String cursor, String atCol, String idCol) {
        if (cursor == null || cursor.isBlank()) return;
        try {
            String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
            Instant at = Instant.parse(c[0]);
            sql.append(" and (").append(atCol).append(", ").append(idCol).append(") < (?, ?)");
            args.add(Timestamp.from(at));
            args.add(c[1]);
        } catch (RuntimeException e) {
            throw new RevenueException(RevenueException.Kind.INVALID, "invalid cursor");
        }
    }

    static String cursor(Instant at, String id) { return Base64.getUrlEncoder().withoutPadding().encodeToString((at + "|" + id).getBytes()); }

    static <T> Page<T> page(List<T> rows, int limit, Function<T, String> cursorOf) {
        if (rows.size() <= limit) return new Page<>(rows, null);
        List<T> items = new ArrayList<>(rows.subList(0, limit));
        return new Page<>(items, cursorOf.apply(items.get(items.size() - 1)));
    }
}
