package com.opeshealth.orders_medication.infrastructure;

import com.opeshealth.orders_medication.application.RxRepository;
import com.opeshealth.orders_medication.domain.Rx;
import com.opeshealth.platform.domain.TenantContext;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;

/** JDBC adapter of the prescription order tables. RLS comes from the surrounding tenant transaction; the tenant is also in every predicate. */
public class JdbcRxRepository implements RxRepository {
    private static final String ORDER = "tenant_id, id, facility_id, patient_id, encounter_id, state, origin, prescriber_id, prescriber_licence_number, signature_ref, verified_by, verified_at, reject_reason, "
            + "cancel_reason, legacy_ref, migrated_at, created_by, created_at, updated_at, version, external_prescriber_name, external_prescriber_facility, external_prescription_date, walk_in_name";
    private final JdbcTemplate jdbc;

    public JdbcRxRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Instant ts(ResultSet rs, String c) throws SQLException { Timestamp t = rs.getTimestamp(c); return t == null ? null : t.toInstant(); }

    private Rx.Order order(ResultSet rs, List<Rx.Line> lines) throws SQLException {
        return new Rx.Order(rs.getString("id"), rs.getString("facility_id"), rs.getString("patient_id"), rs.getString("encounter_id"), Rx.State.fromDb(rs.getString("state")), Rx.Origin.fromDb(rs.getString("origin")),
                rs.getString("prescriber_id"), rs.getString("prescriber_licence_number"), rs.getString("signature_ref"), rs.getString("verified_by"), ts(rs, "verified_at"), rs.getString("reject_reason"),
                rs.getString("cancel_reason"), rs.getString("legacy_ref"), ts(rs, "migrated_at"), rs.getString("created_by"), ts(rs, "created_at"), ts(rs, "updated_at"), rs.getLong("version"), lines,
                "external".equals(rs.getString("origin")) ? new Rx.External(rs.getString("external_prescriber_name"), rs.getString("external_prescriber_facility"),
                        rs.getDate("external_prescription_date") == null ? null : rs.getDate("external_prescription_date").toLocalDate(), rs.getString("walk_in_name")) : null);
    }

    private List<Rx.Line> lines(String t, String orderId) {
        return jdbc.query("select line_no, medication_id, medication_name, dosage, frequency, duration_days, quantity_ordered, quantity_dispensed, quantity_returned, instructions "
                + "from orders_medication.rx_order_line where tenant_id = ? and order_id = ? order by line_no", (rs, n) -> new Rx.Line(rs.getInt("line_no"), rs.getString("medication_id"), rs.getString("medication_name"),
                rs.getString("dosage"), rs.getString("frequency"), rs.getInt("duration_days"), rs.getInt("quantity_ordered"), rs.getInt("quantity_dispensed"), rs.getInt("quantity_returned"),
                rs.getString("instructions")), t, orderId);   // at most 50 lines per order
    }

    private void insertLines(String t, String orderId, List<Rx.Line> lines) {
        for (Rx.Line l : lines)
            jdbc.update("insert into orders_medication.rx_order_line (tenant_id, order_id, line_no, medication_id, medication_name, dosage, frequency, duration_days, quantity_ordered, quantity_dispensed, quantity_returned, instructions) "
                    + "values (?,?,?,?,?,?,?,?,?,?,?,?)", t, orderId, l.lineNo(), l.medicationId(), l.medicationName(), l.dosage(), l.frequency(), l.durationDays(), l.quantityOrdered(), l.quantityDispensed(),
                    l.quantityReturned(), l.instructions());
    }

    @Override
    public void insert(String t, Rx.Order o) {
        Rx.External x = o.external();
        jdbc.update("insert into orders_medication.rx_order (" + ORDER + ") values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)", t, o.id(), o.facilityId(), o.patientId(), o.encounterId(), o.state().db(), o.origin().db(),
                o.prescriberId(), o.prescriberLicenceNumber(), o.signatureRef(), o.verifiedBy(), o.verifiedAt() == null ? null : Timestamp.from(o.verifiedAt()), o.rejectReason(), o.cancelReason(), o.legacyRef(),
                o.migratedAt() == null ? null : Timestamp.from(o.migratedAt()), o.createdBy(), Timestamp.from(o.createdAt()), Timestamp.from(o.updatedAt()), o.version(),
                x == null ? null : x.prescriberName(), x == null ? null : x.prescriberFacility(), x == null || x.prescriptionDate() == null ? null : java.sql.Date.valueOf(x.prescriptionDate()), x == null ? null : x.walkInName());
        insertLines(t, o.id(), o.lines());
    }

    @Override
    public Optional<Rx.Order> find(String t, String id, boolean forUpdate) {
        List<Rx.Order> r = jdbc.query("select " + ORDER + " from orders_medication.rx_order where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), (rs, n) -> order(rs, List.of()), t, id);
        return r.isEmpty() ? Optional.empty() : Optional.of(r.get(0).withLines(lines(t, id)));
    }

    @Override
    public boolean update(String t, Rx.Order o, long expectedVersion) {
        return jdbc.update("update orders_medication.rx_order set state = ?, prescriber_id = ?, prescriber_licence_number = ?, signature_ref = ?, verified_by = ?, verified_at = ?, reject_reason = ?, cancel_reason = ?, "
                + "updated_at = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?", o.state().db(), o.prescriberId(), o.prescriberLicenceNumber(), o.signatureRef(), o.verifiedBy(),
                o.verifiedAt() == null ? null : Timestamp.from(o.verifiedAt()), o.rejectReason(), o.cancelReason(), Timestamp.from(o.updatedAt()), t, o.id(), expectedVersion) == 1;
    }

    @Override
    public void replaceLines(String t, String orderId, List<Rx.Line> lines) {
        jdbc.update("delete from orders_medication.rx_order_line where tenant_id = ? and order_id = ?", t, orderId);
        insertLines(t, orderId, lines);
    }

    @Override
    public void insertRevision(String t, String orderId, String snapshotJson, String actor, Instant at) {
        jdbc.update("insert into orders_medication.rx_order_revision (tenant_id, order_id, revision, snapshot, changed_by, changed_at) "
                + "select ?, ?, coalesce(max(revision), 0) + 1, ?::jsonb, ?, ? from orders_medication.rx_order_revision where tenant_id = ? and order_id = ?", t, orderId, snapshotJson, actor, Timestamp.from(at), t, orderId);
    }

    @Override
    public void addToLine(String t, String orderId, int lineNo, int dispensedDelta, int returnedDelta) {
        jdbc.update("update orders_medication.rx_order_line set quantity_dispensed = quantity_dispensed + ?, quantity_returned = quantity_returned + ? where tenant_id = ? and order_id = ? and line_no = ?",
                dispensedDelta, returnedDelta, t, orderId, lineNo);
    }

    private static final String DISP = "id, order_id, line_no, facility_id, kind, quantity, requested, lot_id, stock_ref, billing_ref, reason, actor, occurred_at";

    private static Rx.Dispensing dispensing(ResultSet rs) throws SQLException {
        return new Rx.Dispensing(rs.getString("id"), rs.getString("order_id"), rs.getInt("line_no"), rs.getString("facility_id"), Rx.DispensingKind.fromDb(rs.getString("kind")), rs.getInt("quantity"),
                rs.getInt("requested"), rs.getString("lot_id"), rs.getString("stock_ref"), rs.getString("billing_ref"), rs.getString("reason"), rs.getString("actor"), ts(rs, "occurred_at"));
    }

    @Override
    public void insertDispensing(String t, Rx.Dispensing d) {
        jdbc.update("insert into orders_medication.rx_dispensing (tenant_id, " + DISP + ") values (?,?,?,?,?,?,?,?,?,?,?,?,?,?)", t, d.id(), d.orderId(), d.lineNo(), d.facilityId(), d.kind().db(), d.quantity(),
                d.requested(), d.lotId(), d.stockRef(), d.billingRef(), d.reason(), d.actor(), Timestamp.from(d.occurredAt()));
    }

    @Override
    public Optional<Rx.Dispensing> findDispensing(String t, String id) {
        return jdbc.query("select " + DISP + " from orders_medication.rx_dispensing where tenant_id = ? and id = ?", (rs, n) -> dispensing(rs), t, id).stream().findFirst();
    }

    @Override
    public Page<Rx.Dispensing> dispensings(String t, String orderId, String cursor, int limit) {
        List<Object> args = new ArrayList<>(List.of(t, orderId));
        String where = "where tenant_id = ? and order_id = ?";
        if (cursor != null && !cursor.isBlank()) {
            String[] p = cursor.split("\\|", 2);
            if (p.length != 2) throw new IllegalArgumentException("bad cursor");
            where += " and (occurred_at, id) > (?, ?)";
            args.add(Timestamp.from(Instant.parse(p[0])));
            args.add(p[1]);
        }
        args.add(limit + 1);
        List<Rx.Dispensing> rows = jdbc.query("select " + DISP + " from orders_medication.rx_dispensing " + where + " order by occurred_at, id limit ?", (rs, n) -> dispensing(rs), args.toArray());
        String next = null;
        if (rows.size() > limit) { rows = new ArrayList<>(rows.subList(0, limit)); var last = rows.get(rows.size() - 1); next = last.occurredAt() + "|" + last.id(); }
        return new Page<>(rows, next);
    }

    @Override
    public Page<Rx.Order> page(String t, Set<String> scope, String patientId, String encounterId, Rx.State state, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + ORDER + " from orders_medication.rx_order where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (!scope.contains(TenantContext.ALL_FACILITIES)) {
            if (scope.isEmpty()) sql.append(" and false");
            else { sql.append(" and facility_id in (").append(String.join(",", Collections.nCopies(scope.size(), "?"))).append(")"); args.addAll(scope); }
        }
        if (patientId != null) { sql.append(" and patient_id = ?"); args.add(patientId); }
        if (encounterId != null) { sql.append(" and encounter_id = ?"); args.add(encounterId); }
        if (state != null) { sql.append(" and state = ?"); args.add(state.db()); }
        if (cursor != null && !cursor.isBlank()) {
            String[] p = cursor.split("\\|", 2);
            if (p.length != 2) throw new IllegalArgumentException("bad cursor");
            sql.append(" and (created_at, id) < (?, ?)");
            args.add(Timestamp.from(Instant.parse(p[0])));
            args.add(p[1]);
        }
        sql.append(" order by created_at desc, id desc limit ?");
        args.add(limit + 1);
        List<Rx.Order> rows = jdbc.query(sql.toString(), (rs, n) -> order(rs, List.of()), args.toArray());
        String next = null;
        if (rows.size() > limit) { rows = new ArrayList<>(rows.subList(0, limit)); var last = rows.get(rows.size() - 1); next = last.createdAt() + "|" + last.id(); }
        // lines of the page in ONE query (no per-row lookup)
        Map<String, List<Rx.Line>> byOrder = new LinkedHashMap<>();
        if (!rows.isEmpty()) {
            List<Object> la = new ArrayList<>(List.of(t));
            for (Rx.Order o : rows) la.add(o.id());
            jdbc.query("select order_id, line_no, medication_id, medication_name, dosage, frequency, duration_days, quantity_ordered, quantity_dispensed, quantity_returned, instructions from orders_medication.rx_order_line "
                    + "where tenant_id = ? and order_id in (" + String.join(",", Collections.nCopies(rows.size(), "?")) + ") order by order_id, line_no", rs -> {
                byOrder.computeIfAbsent(rs.getString("order_id"), k -> new ArrayList<>()).add(new Rx.Line(rs.getInt("line_no"), rs.getString("medication_id"), rs.getString("medication_name"), rs.getString("dosage"),
                        rs.getString("frequency"), rs.getInt("duration_days"), rs.getInt("quantity_ordered"), rs.getInt("quantity_dispensed"), rs.getInt("quantity_returned"), rs.getString("instructions")));
            }, la.toArray());
        }
        List<Rx.Order> full = new ArrayList<>();
        for (Rx.Order o : rows) full.add(o.withLines(byOrder.getOrDefault(o.id(), List.of())));
        return new Page<>(full, next);
    }

    @Override
    public List<Rx.Order> dispensableFor(String t, String encounterId, String medicationId) {
        List<String> ids = jdbc.queryForList("select o.id from orders_medication.rx_order o where o.tenant_id = ? and o.encounter_id = ? and o.state in ('pharmacist_verified', 'partially_dispensed') "
                + "and exists (select 1 from orders_medication.rx_order_line l where l.tenant_id = o.tenant_id and l.order_id = o.id and l.medication_id = ? and l.quantity_dispensed < l.quantity_ordered) "
                + "order by o.created_at, o.id limit 20", String.class, t, encounterId, medicationId);
        List<Rx.Order> out = new ArrayList<>();
        for (String id : ids) find(t, id, true).ifPresent(out::add);
        return out;
    }

    // ---- C-14 (W5) ------------------------------------------------------------------------------------------------------------
    @Override
    public void insertDispensing(String t, Rx.Dispensing d, String scanBarcode, String scanSkippedReason, String voidsDispensingId) {
        jdbc.update("insert into orders_medication.rx_dispensing (tenant_id, " + DISP + ", scan_barcode, scan_skipped_reason, voids_dispensing_id) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)", t, d.id(), d.orderId(),
                d.lineNo(), d.facilityId(), d.kind().db(), d.quantity(), d.requested(), d.lotId(), d.stockRef(), d.billingRef(), d.reason(), d.actor(), Timestamp.from(d.occurredAt()), scanBarcode,
                scanSkippedReason, voidsDispensingId);
    }

    @Override
    public Optional<Rx.Dispensing> findVoidOf(String t, String dispensingId) {
        return jdbc.query("select " + DISP + " from orders_medication.rx_dispensing where tenant_id = ? and voids_dispensing_id = ?", (rs, n) -> dispensing(rs), t, dispensingId).stream().findFirst();
    }

    @Override
    public void insertOverride(String t, OverrideRecord o) {
        jdbc.update("insert into orders_medication.rx_verification_override (tenant_id, id, order_id, order_version, facility_id, alert_key, alert_type, severity, message, dataset_id, reason, actor, occurred_at)"
                + " values (?,?,?,?,?,?,?,?,?,?,?,?,?)", t, o.id(), o.orderId(), o.orderVersion(), o.facilityId(), o.alertKey(), o.alertType(), o.severity(), o.message(), o.datasetId(), o.reason(), o.actor(),
                Timestamp.from(o.occurredAt()));
    }

    @Override
    public List<OverrideRecord> overrides(String t, String orderId) {
        return jdbc.query("select id, order_id, order_version, facility_id, alert_key, alert_type, severity, message, dataset_id, reason, actor, occurred_at from orders_medication.rx_verification_override"
                + " where tenant_id = ? and order_id = ? order by occurred_at, id", (rs, n) -> new OverrideRecord(rs.getString("id"), rs.getString("order_id"), rs.getLong("order_version"), rs.getString("facility_id"),
                rs.getString("alert_key"), rs.getString("alert_type"), rs.getString("severity"), rs.getString("message"), rs.getString("dataset_id"), rs.getString("reason"), rs.getString("actor"),
                ts(rs, "occurred_at")), t, orderId);
    }
}
