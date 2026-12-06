package com.opeshealth.orders_medication.infrastructure;

import com.opeshealth.orders_medication.application.EmarRepository;
import com.opeshealth.orders_medication.domain.Emar.*;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/** JdbcTemplate adapter; every statement filters by tenant explicitly AND runs under forced RLS. */
public class JdbcEmarRepository implements EmarRepository {
    private static Instant ts(java.sql.ResultSet rs, String c) throws java.sql.SQLException { Timestamp t = rs.getTimestamp(c); return t == null ? null : t.toInstant(); }
    private static final RowMapper<Order> OMAP = (rs, i) -> new Order(rs.getString("id"), rs.getString("facility_id"), rs.getString("patient_id"), rs.getString("drug_code"), rs.getString("drug_name"), rs.getString("drug_class"),
            rs.getBigDecimal("dose_value"), rs.getString("dose_unit"), rs.getString("route"), rs.getBoolean("time_critical"), rs.getString("ordered_by"), ts(rs, "created_at"), rs.getBoolean("prn"), (Integer) rs.getObject("prn_min_interval_minutes", Integer.class));
    private static final RowMapper<Administration> AMAP = (rs, i) -> new Administration(rs.getString("id"), rs.getString("order_id"), rs.getString("facility_id"), rs.getString("patient_id"), ts(rs, "scheduled_at"), rs.getString("status"),
            rs.getString("reason_code"), rs.getString("reason_note"), ts(rs, "administered_at"), rs.getString("administered_by"), rs.getString("second_checker"), (Boolean) rs.getObject("within_window"), rs.getString("late_reason"));
    private final JdbcTemplate jdbc;

    public JdbcEmarRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public Optional<Config> config(String t) {
        return jdbc.query("select version, window_minutes, time_critical_window_minutes, updated_by, updated_at from orders_medication.emar_config where tenant_id = ?",
                (rs, i) -> new Config(rs.getLong(1), rs.getInt(2), rs.getInt(3), true, rs.getString(4), ts(rs, "updated_at")), t).stream().findFirst();
    }

    @Override
    public boolean saveConfig(String t, long expected, int window, int tc, String by, Instant at) {
        if (expected == 0) return jdbc.update("insert into orders_medication.emar_config (tenant_id, version, window_minutes, time_critical_window_minutes, updated_by, updated_at) values (?,1,?,?,?,?) on conflict do nothing", t, window, tc, by, Timestamp.from(at)) == 1;
        return jdbc.update("update orders_medication.emar_config set version = version + 1, window_minutes = ?, time_critical_window_minutes = ?, updated_by = ?, updated_at = ? where tenant_id = ? and version = ?", window, tc, by, Timestamp.from(at), t, expected) == 1;
    }

    @Override
    public List<HighAlert> highAlerts(String t) {
        return jdbc.query("select drug_key, label, source, created_by, created_at from orders_medication.emar_high_alert where tenant_id = ? order by drug_key",
                (rs, i) -> new HighAlert(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), ts(rs, "created_at")), t);
    }

    @Override
    public boolean addHighAlert(String t, HighAlert h) {
        return jdbc.update("insert into orders_medication.emar_high_alert (tenant_id, drug_key, label, source, created_by, created_at) values (?,?,?,?,?,?) on conflict do nothing", t, h.drugKey(), h.label(), h.source(), h.createdBy(), Timestamp.from(h.createdAt())) == 1;
    }

    @Override
    public boolean removeHighAlert(String t, String key) { return jdbc.update("delete from orders_medication.emar_high_alert where tenant_id = ? and drug_key = ?", t, key) == 1; }

    @Override
    public boolean isHighAlert(String t, String code, String cls) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from orders_medication.emar_high_alert where tenant_id = ? and drug_key in (lower(btrim(?)), lower(btrim(coalesce(?, '')))))", Boolean.class, t, code, cls));
    }

    @Override
    public void insertOrder(String t, Order o) {
        jdbc.update("insert into orders_medication.emar_order (tenant_id, id, facility_id, patient_id, drug_code, drug_name, drug_class, dose_value, dose_unit, route, time_critical, ordered_by, created_at, prn, prn_min_interval_minutes) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                t, o.id(), o.facilityId(), o.patientId(), o.drugCode(), o.drugName(), o.drugClass(), o.doseValue(), o.doseUnit(), o.route(), o.timeCritical(), o.orderedBy(), Timestamp.from(o.createdAt()), o.prn(), o.prnMinIntervalMinutes());
    }

    @Override
    public Optional<Order> order(String t, String id) { return jdbc.query("select * from orders_medication.emar_order where tenant_id = ? and id = ?", OMAP, t, id).stream().findFirst(); }

    @Override
    public List<Order> orders(String t, String patientId, Boolean prn, Set<String> fac, int limit) {
        boolean all = fac.contains("*");
        return jdbc.query("select * from orders_medication.emar_order where tenant_id = ? and (?::text is null or patient_id = ?) and (?::boolean is null or prn = ?) and (? or facility_id is null or facility_id = any (?)) order by created_at desc, id desc limit ?",
                OMAP, t, patientId, patientId, prn, prn, all, fac.toArray(new String[0]), limit);
    }

    @Override
    public java.util.Map<String, Instant> lastGiven(String t, java.util.Collection<String> orderIds) {
        java.util.Map<String, Instant> m = new java.util.HashMap<>();
        if (orderIds.isEmpty()) return m;
        jdbc.query("select order_id, max(administered_at) as last_at from orders_medication.emar_administration where tenant_id = ? and order_id = any (?) and status = 'given' group by order_id",
                (java.sql.ResultSet rs) -> { m.put(rs.getString("order_id"), ts(rs, "last_at")); }, t, orderIds.toArray(new String[0]));
        return m;
    }

    @Override
    public void lockOrder(String t, String orderId) {
        jdbc.query("select pg_advisory_xact_lock(hashtextextended('emar-prn|' || ? || '|' || ?, 0))", (java.sql.ResultSet rs) -> { }, t, orderId);
    }

    @Override
    public void insertAdministration(String t, Administration a) {
        jdbc.update("insert into orders_medication.emar_administration (tenant_id, id, order_id, facility_id, patient_id, scheduled_at) values (?,?,?,?,?,?)", t, a.id(), a.orderId(), a.facilityId(), a.patientId(), Timestamp.from(a.scheduledAt()));
    }

    @Override
    public Optional<Administration> administration(String t, String id) { return jdbc.query("select * from orders_medication.emar_administration where tenant_id = ? and id = ?", AMAP, t, id).stream().findFirst(); }

    @Override
    public Optional<Administration> administrationForDecision(String tenant, String taskId, String receiptKey) {
        // All scheduled decisions acquire locks in this order. A key can also be presented to another task.
        if (receiptKey != null) {
            jdbc.query("select pg_advisory_xact_lock(hashtextextended(? || '|' || ?, 0))",
                    (java.sql.ResultSet rs) -> { }, tenant, receiptKey);
        }
        return jdbc.query("select * from orders_medication.emar_administration where tenant_id = ? and id = ? for update",
                AMAP, tenant, taskId).stream().findFirst();
    }

    @Override
    public List<Administration> administrationsForOrder(String t, String orderId, int limit) {
        return jdbc.query("select * from orders_medication.emar_administration where tenant_id = ? and order_id = ? order by scheduled_at, id limit ?", AMAP, t, orderId, limit);
    }

    @Override
    public List<Administration> administrations(String t, String patientId, String status, Instant dueBefore, Set<String> fac, int limit) {
        boolean all = fac.contains("*");
        return jdbc.query("select * from orders_medication.emar_administration where tenant_id = ? and (?::text is null or patient_id = ?) and (?::text is null or status = ?) and (?::timestamptz is null or scheduled_at <= ?) and (? or facility_id is null or facility_id = any (?)) order by scheduled_at, id limit ?",
                AMAP, t, patientId, patientId, status, status, dueBefore == null ? null : Timestamp.from(dueBefore), dueBefore == null ? null : Timestamp.from(dueBefore), all, fac.toArray(new String[0]), limit);
    }

    @Override
    public boolean decide(String t, Administration a) {
        return jdbc.update("update orders_medication.emar_administration set status = ?, reason_code = ?, reason_note = ?, administered_at = ?, administered_by = ?, second_checker = ?, within_window = ?, late_reason = ? where tenant_id = ? and id = ? and status = 'scheduled'",
                a.status(), a.reasonCode(), a.reasonNote(), a.administeredAt() == null ? null : Timestamp.from(a.administeredAt()), a.administeredBy(), a.secondChecker(), a.withinWindow(), a.lateReason(), t, a.id()) == 1;
    }

    private static final RowMapper<ProductBarcode> BMAP = (rs, i) -> new ProductBarcode(rs.getString("id"), rs.getString("barcode"), rs.getString("drug_code"), rs.getString("label"), rs.getString("lot_number"),
            rs.getObject("expiry", java.time.LocalDate.class), rs.getString("created_by"), ts(rs, "created_at"));

    @Override
    public Optional<ProductBarcode> productBarcode(String t, String barcode) {
        return jdbc.query("select * from orders_medication.emar_product_barcode where tenant_id = ? and barcode = ?", BMAP, t, barcode).stream().findFirst();
    }

    @Override
    public List<ProductBarcode> productBarcodes(String t, String drugCode, int limit) {
        return jdbc.query("select * from orders_medication.emar_product_barcode where tenant_id = ? and (?::text is null or drug_code = ?) order by drug_code, barcode limit ?", BMAP, t, drugCode, drugCode, limit);
    }

    @Override
    public boolean addProductBarcode(String t, ProductBarcode b) {
        return jdbc.update("insert into orders_medication.emar_product_barcode (tenant_id, id, barcode, drug_code, label, lot_number, expiry, created_by, created_at) values (?,?,?,?,?,?,?,?,?) on conflict do nothing",
                t, b.id(), b.barcode(), b.drugCode(), b.label(), b.lotNumber(), b.expiry(), b.createdBy(), Timestamp.from(b.createdAt())) == 1;
    }

    @Override
    public boolean removeProductBarcode(String t, String id) { return jdbc.update("delete from orders_medication.emar_product_barcode where tenant_id = ? and id = ?", t, id) == 1; }

    @Override
    public void saveEvidence(String t, String taskId, Evidence e) {
        // the decided-row guard trigger only allows updates while status = 'scheduled', so evidence is written BEFORE decide() in the same transaction
        jdbc.update("update orders_medication.emar_administration set patient_id_method = ?, patient_id_reason = ?, identity_confirmed = ?, product_id_method = ?, product_id_reason = ?, product_barcode = ?, product_lot = ?, "
                + "allergy_override_reason = ?, second_check_method = ?, witnessed_at = ? where tenant_id = ? and id = ? and status = 'scheduled'",
                e.patientIdMethod(), e.patientIdReason(), e.identityConfirmed(), e.productIdMethod(), e.productIdReason(), e.productBarcode(), e.productLot(), e.allergyOverrideReason(), e.secondCheckMethod(), e.witnessedAt() == null ? null : Timestamp.from(e.witnessedAt()), t, taskId);
    }

    @Override
    public Optional<Evidence> evidence(String t, String taskId) {
        return jdbc.query("select patient_id_method, patient_id_reason, identity_confirmed, product_id_method, product_id_reason, product_barcode, product_lot, allergy_override_reason, second_check_method, witnessed_at "
                + "from orders_medication.emar_administration where tenant_id = ? and id = ? and patient_id_method is not null",
                (rs, i) -> new Evidence(rs.getString(1), rs.getString(2), rs.getBoolean(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getString(9), ts(rs, "witnessed_at")), t, taskId).stream().findFirst();
    }

    @Override
    public Optional<WitnessPin> witnessPin(String t, String subjectId) {
        return jdbc.query("select subject_id, pin_hash, failed_attempts, locked_until from orders_medication.emar_witness_pin where tenant_id = ? and subject_id = ?",
                (rs, i) -> new WitnessPin(rs.getString(1), rs.getString(2), rs.getInt(3), ts(rs, "locked_until")), t, subjectId).stream().findFirst();
    }

    @Override
    public void upsertWitnessPin(String t, String subjectId, String pinHash, Instant at) {
        jdbc.update("insert into orders_medication.emar_witness_pin (tenant_id, subject_id, pin_hash, failed_attempts, locked_until, updated_at) values (?,?,?,0,null,?) "
                + "on conflict (tenant_id, subject_id) do update set pin_hash = excluded.pin_hash, failed_attempts = 0, locked_until = null, updated_at = excluded.updated_at", t, subjectId, pinHash, Timestamp.from(at));
    }

    @Override
    public boolean deleteWitnessPin(String t, String subjectId) { return jdbc.update("delete from orders_medication.emar_witness_pin where tenant_id = ? and subject_id = ?", t, subjectId) == 1; }

    @Override
    public void recordPinFailure(String t, String subjectId, int failed, Instant lockedUntil, Instant at) {
        jdbc.update("update orders_medication.emar_witness_pin set failed_attempts = ?, locked_until = ?, updated_at = ? where tenant_id = ? and subject_id = ?",
                failed, lockedUntil == null ? null : Timestamp.from(lockedUntil), Timestamp.from(at), t, subjectId);
    }

    @Override
    public void insertWitnessToken(String t, String hash, String taskId, String witnessId, String giverId, Instant created, Instant expires) {
        jdbc.update("insert into orders_medication.emar_witness_token (tenant_id, token_hash, task_id, witness_id, giver_id, created_at, expires_at) values (?,?,?,?,?,?,?)",
                t, hash, taskId, witnessId, giverId, Timestamp.from(created), Timestamp.from(expires));
    }

    @Override
    public Optional<String> consumeWitnessToken(String t, String hash, String taskId, String giverId, Instant now) {
        return jdbc.query("update orders_medication.emar_witness_token set used_at = ? where tenant_id = ? and token_hash = ? and task_id = ? and giver_id = ? and used_at is null and expires_at > ? returning witness_id",
                (rs, i) -> rs.getString(1), Timestamp.from(now), t, hash, taskId, giverId, Timestamp.from(now)).stream().findFirst();
    }

    @Override
    public void insertPrnWitnessToken(String t, String hash, String orderId, String witnessId, String giverId, Instant created, Instant expires) {
        jdbc.update("insert into orders_medication.emar_witness_token (tenant_id, token_hash, order_id, witness_id, giver_id, created_at, expires_at) values (?,?,?,?,?,?,?)",
                t, hash, orderId, witnessId, giverId, Timestamp.from(created), Timestamp.from(expires));
    }

    @Override
    public Optional<String> consumePrnWitnessToken(String t, String hash, String orderId, String giverId, Instant now) {
        return jdbc.query("update orders_medication.emar_witness_token set used_at = ? where tenant_id = ? and token_hash = ? and order_id = ? and giver_id = ? and used_at is null and expires_at > ? returning witness_id",
                (rs, i) -> rs.getString(1), Timestamp.from(now), t, hash, orderId, giverId, Timestamp.from(now)).stream().findFirst();
    }

    @Override
    public boolean recordReceipt(String t, String id, Receipt r) {
        return jdbc.update("update orders_medication.emar_administration set received_at = ?, recorded_offline = ?, device_clock_skew_seconds = ?, clock_skew_flagged = ? where tenant_id = ? and id = ? and status = 'scheduled'",
                Timestamp.from(r.receivedAt()), r.recordedOffline(), r.deviceClockSkewSeconds(), r.clockSkewFlagged(), t, id) == 1;
    }

    @Override
    public Optional<Receipt> receipt(String t, String id) {
        return jdbc.query("select received_at, recorded_offline, device_clock_skew_seconds, clock_skew_flagged from orders_medication.emar_administration where tenant_id = ? and id = ? and received_at is not null",
                (rs, i) -> new Receipt(ts(rs, "received_at"), rs.getBoolean("recorded_offline"), (Long) rs.getObject("device_clock_skew_seconds", Long.class), rs.getBoolean("clock_skew_flagged")), t, id).stream().findFirst();
    }

    private static final RowMapper<OfflineReview> RMAP = (rs, i) -> new OfflineReview(rs.getString("id"), rs.getString("task_id"), rs.getString("facility_id"), rs.getString("patient_id"), rs.getString("write_kind"),
            rs.getString("idempotency_key"), (Integer) rs.getObject("error_status", Integer.class), rs.getString("error_detail"), rs.getString("resolution"), rs.getString("note"), ts(rs, "event_at"), rs.getString("reported_by"), ts(rs, "reported_at"));

    @Override
    public boolean insertOfflineReview(String t, OfflineReview r) {
        return jdbc.update("insert into orders_medication.emar_offline_review (tenant_id, id, task_id, facility_id, patient_id, write_kind, idempotency_key, error_status, error_detail, resolution, note, event_at, reported_by, reported_at) "
                + "values (?,?,?,?,?,?,?,?,?,?,?,?,?,?) on conflict (tenant_id, reported_by, idempotency_key) do nothing",
                t, r.id(), r.taskId(), r.facilityId(), r.patientId(), r.writeKind(), r.idempotencyKey(), r.errorStatus(), r.errorDetail(), r.resolution(), r.note(),
                r.eventAt() == null ? null : Timestamp.from(r.eventAt()), r.reportedBy(), Timestamp.from(r.reportedAt())) == 1;
    }

    @Override
    public Optional<OfflineReview> offlineReview(String t, String reportedBy, String key) {
        return jdbc.query("select * from orders_medication.emar_offline_review where tenant_id = ? and reported_by = ? and idempotency_key = ?", RMAP, t, reportedBy, key).stream().findFirst();
    }
}
