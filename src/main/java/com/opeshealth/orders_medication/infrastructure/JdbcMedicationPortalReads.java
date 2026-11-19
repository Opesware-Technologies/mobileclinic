package com.opeshealth.orders_medication.infrastructure;

import com.opeshealth.orders_medication.application.StockException;
import com.opeshealth.orders_medication.application.MedicationPortalService.Prescription;
import com.opeshealth.orders_medication.application.MedicationPortalService.PrescriptionLine;
import com.opeshealth.orders_medication.application.MedicationPortalService.Page;
import com.opeshealth.orders_medication.application.MedicationPortalService.Reads;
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
public class JdbcMedicationPortalReads implements Reads {
    private final JdbcTemplate jdbc;

    public JdbcMedicationPortalReads(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public Page<Prescription> activePrescriptions(String t, String patientId, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select id, facility_id, encounter_id, state, prescriber_id, created_at, verified_at from orders_medication.rx_order where tenant_id = ? and patient_id = ? and state in ('ordered', 'pharmacist_verified', 'partially_dispensed')");
        List<Object> args = new ArrayList<>(List.of(t, patientId));
        keyset(sql, args, cursor, "created_at", "id");
        sql.append(" order by created_at desc, id desc limit ?");
        args.add(limit + 1);
        List<Prescription> rows = jdbc.query(sql.toString(), (rs, i) -> new Prescription(rs.getString("id"), rs.getString("facility_id"), rs.getString("encounter_id"), rs.getString("state"), rs.getString("prescriber_id"), null, inst(rs, "created_at"), inst(rs, "verified_at"), List.of()), args.toArray());
        rows = rows.stream().map(r -> new Prescription(r.id(), r.facilityId(), r.encounterId(), r.state(), r.prescriberId(), r.prescriberName(), r.createdAt(), r.verifiedAt(), lines(t, r.id()))).toList();
        return page(rows, limit, r -> cursor(r.createdAt(), r.id()));
    }
    private List<PrescriptionLine> lines(String t, String orderId) {
        return jdbc.query("select line_no, medication_name, dosage, frequency, duration_days, quantity_ordered, quantity_dispensed, instructions from orders_medication.rx_order_line where tenant_id = ? and order_id = ? order by line_no",
                (rs, i) -> new PrescriptionLine(rs.getInt("line_no"), rs.getString("medication_name"), rs.getString("dosage"), rs.getString("frequency"), rs.getInt("duration_days"), rs.getInt("quantity_ordered"),
                        rs.getInt("quantity_dispensed"), rs.getString("instructions")), t, orderId);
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
            throw new StockException(StockException.Kind.INVALID, "invalid cursor");
        }
    }

    static String cursor(Instant at, String id) { return Base64.getUrlEncoder().withoutPadding().encodeToString((at + "|" + id).getBytes()); }

    static <T> Page<T> page(List<T> rows, int limit, Function<T, String> cursorOf) {
        if (rows.size() <= limit) return new Page<>(rows, null);
        List<T> items = new ArrayList<>(rows.subList(0, limit));
        return new Page<>(items, cursorOf.apply(items.get(items.size() - 1)));
    }
}
