package com.opeshealth.orders_medication.infrastructure;

import com.opeshealth.orders_medication.application.OrderingRepository;
import com.opeshealth.orders_medication.domain.Ordering.*;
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
import java.util.function.Function;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** JDBC adapter of the G1 module 8, 9 and 10 tables. The tenant is in every predicate (RLS is the second wall); lists are keyset-paged newest first. */
public class JdbcOrderingRepository implements OrderingRepository {
    private final JdbcTemplate jdbc;
    private final JsonMapper json;

    public JdbcOrderingRepository(JdbcTemplate jdbc, JsonMapper json) { this.jdbc = jdbc; this.json = json; }

    private static Instant ts(ResultSet rs, String c) throws SQLException { Timestamp t = rs.getTimestamp(c); return t == null ? null : t.toInstant(); }
    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }
    private String js(Object o) { return json.writeValueAsString(o); }

    /** Generic keyset page: facility scope, equality filters (column -> value, null skipped), cursor "createdAt|id". */
    private <T> Page<T> page(String table, String cols, RowMapper<T> m, String t, Set<String> scope, Map<String, String> filters, String cursor, int limit, Function<T, Instant> created, Function<T, String> id) {
        StringBuilder sql = new StringBuilder("select " + cols + " from orders_medication." + table + " where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (!scope.contains(TenantContext.ALL_FACILITIES)) {
            if (scope.isEmpty()) sql.append(" and false");
            else { sql.append(" and facility_id in (").append(String.join(",", Collections.nCopies(scope.size(), "?"))).append(")"); args.addAll(scope); }
        }
        for (var f : filters.entrySet()) if (f.getValue() != null) { sql.append(" and ").append(f.getKey()).append(" = ?"); args.add(f.getValue()); }
        if (cursor != null && !cursor.isBlank()) {
            String[] p = cursor.split("\\|", 2);
            if (p.length != 2) throw new IllegalArgumentException("bad cursor");
            sql.append(" and (created_at, id) < (?, ?)");
            args.add(Timestamp.from(Instant.parse(p[0])));
            args.add(p[1]);
        }
        sql.append(" order by created_at desc, id desc limit ?");
        args.add(limit + 1);
        List<T> rows = jdbc.query(sql.toString(), m, args.toArray());
        String next = null;
        if (rows.size() > limit) { rows = new ArrayList<>(rows.subList(0, limit)); var last = rows.get(rows.size() - 1); next = created.apply(last) + "|" + id.apply(last); }
        return new Page<>(rows, next);
    }

    private <T> Optional<T> find(String table, String cols, RowMapper<T> m, String t, String id, boolean forUpdate) {
        List<T> r = jdbc.query("select " + cols + " from orders_medication." + table + " where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), m, t, id);
        return r.isEmpty() ? Optional.empty() : Optional.of(r.get(0));
    }

    // ---- order sets --------------------------------------------------------------------------------------------------------
    private static final String OS = "id, facility_id, name, description, status, items::text as items, content_rev, created_by, updated_by, created_at, updated_at, version";
    private OrderSet orderSet(ResultSet rs, int n) throws SQLException {
        return new OrderSet(rs.getString("id"), rs.getString("facility_id"), rs.getString("name"), rs.getString("description"), rs.getString("status"),
                json.readValue(rs.getString("items"), new TypeReference<List<Item>>() {}), rs.getInt("content_rev"), rs.getString("created_by"), rs.getString("updated_by"), ts(rs, "created_at"), ts(rs, "updated_at"), rs.getLong("version"));
    }
    @Override public void insertOrderSet(String t, OrderSet o) {
        jdbc.update("insert into orders_medication.order_set (tenant_id, " + OS.replace("items::text as items", "items") + ") values (?,?,?,?,?,?,?::jsonb,?,?,?,?,?,?)", t, o.id(), o.facilityId(), o.name(), o.description(), o.status(), js(o.items()),
                o.contentRev(), o.createdBy(), o.updatedBy(), ts(o.createdAt()), ts(o.updatedAt()), o.version());
    }
    @Override public Optional<OrderSet> findOrderSet(String t, String id, boolean forUpdate) { return find("order_set", OS, this::orderSet, t, id, forUpdate); }
    @Override public boolean updateOrderSet(String t, OrderSet o, long v) {
        return jdbc.update("update orders_medication.order_set set name = ?, description = ?, status = ?, items = ?::jsonb, content_rev = ?, updated_by = ?, updated_at = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?",
                o.name(), o.description(), o.status(), js(o.items()), o.contentRev(), o.updatedBy(), ts(o.updatedAt()), t, o.id(), v) == 1;
    }
    @Override public void insertOrderSetRevision(String t, OrderSet b, String actor, Instant at) {
        jdbc.update("insert into orders_medication.order_set_revision (tenant_id, order_set_id, content_rev, name, items, changed_by, changed_at) values (?,?,?,?,?::jsonb,?,?)", t, b.id(), b.contentRev(), b.name(), js(b.items()), actor, ts(at));
    }
    @Override public Page<OrderSet> pageOrderSets(String t, Set<String> scope, String status, String cursor, int limit) {
        Map<String, String> f = new LinkedHashMap<>(); f.put("status", status);
        return page("order_set", OS, this::orderSet, t, scope, f, cursor, limit, OrderSet::createdAt, OrderSet::id);
    }

    // ---- verbal orders -----------------------------------------------------------------------------------------------------
    private static final String VO = "id, facility_id, patient_id, encounter_id, channel, order_text, prescriber_id, recorded_by, read_back, state, decided_by, decided_at, reject_reason, created_at, updated_at, version";
    private VerbalOrder verbal(ResultSet rs, int n) throws SQLException {
        return new VerbalOrder(rs.getString("id"), rs.getString("facility_id"), rs.getString("patient_id"), rs.getString("encounter_id"), rs.getString("channel"), rs.getString("order_text"), rs.getString("prescriber_id"),
                rs.getString("recorded_by"), rs.getBoolean("read_back"), rs.getString("state"), rs.getString("decided_by"), ts(rs, "decided_at"), rs.getString("reject_reason"), ts(rs, "created_at"), ts(rs, "updated_at"), rs.getLong("version"));
    }
    @Override public void insertVerbal(String t, VerbalOrder o) {
        jdbc.update("insert into orders_medication.verbal_order (tenant_id, " + VO + ") values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)", t, o.id(), o.facilityId(), o.patientId(), o.encounterId(), o.channel(), o.orderText(), o.prescriberId(),
                o.recordedBy(), o.readBack(), o.state(), o.decidedBy(), ts(o.decidedAt()), o.rejectReason(), ts(o.createdAt()), ts(o.updatedAt()), o.version());
    }
    @Override public Optional<VerbalOrder> findVerbal(String t, String id, boolean forUpdate) { return find("verbal_order", VO, this::verbal, t, id, forUpdate); }
    @Override public boolean updateVerbal(String t, VerbalOrder o, long v) {
        return jdbc.update("update orders_medication.verbal_order set state = ?, decided_by = ?, decided_at = ?, reject_reason = ?, updated_at = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?",
                o.state(), o.decidedBy(), ts(o.decidedAt()), o.rejectReason(), ts(o.updatedAt()), t, o.id(), v) == 1;
    }
    @Override public Page<VerbalOrder> pageVerbal(String t, Set<String> scope, String patientId, String state, String cursor, int limit) {
        Map<String, String> f = new LinkedHashMap<>(); f.put("patient_id", patientId); f.put("state", state);
        return page("verbal_order", VO, this::verbal, t, scope, f, cursor, limit, VerbalOrder::createdAt, VerbalOrder::id);
    }

    // ---- medication reconciliation ----------------------------------------------------------------------------------------
    private static final String MR = "id, facility_id, patient_id, encounter_id, context, state, lines::text as lines, completed_by, completed_at, created_by, created_at, updated_at, version";
    private Reconciliation recon(ResultSet rs, int n) throws SQLException {
        return new Reconciliation(rs.getString("id"), rs.getString("facility_id"), rs.getString("patient_id"), rs.getString("encounter_id"), rs.getString("context"), rs.getString("state"),
                json.readValue(rs.getString("lines"), new TypeReference<List<ReconLine>>() {}), rs.getString("completed_by"), ts(rs, "completed_at"), rs.getString("created_by"), ts(rs, "created_at"), ts(rs, "updated_at"), rs.getLong("version"));
    }
    @Override public void insertRecon(String t, Reconciliation r) {
        jdbc.update("insert into orders_medication.med_reconciliation (tenant_id, " + MR.replace("lines::text as lines", "lines") + ") values (?,?,?,?,?,?,?,?::jsonb,?,?,?,?,?,?)", t, r.id(), r.facilityId(), r.patientId(), r.encounterId(), r.context(),
                r.state(), js(r.lines()), r.completedBy(), ts(r.completedAt()), r.createdBy(), ts(r.createdAt()), ts(r.updatedAt()), r.version());
    }
    @Override public Optional<Reconciliation> findRecon(String t, String id, boolean forUpdate) { return find("med_reconciliation", MR, this::recon, t, id, forUpdate); }
    @Override public boolean updateRecon(String t, Reconciliation r, long v) {
        return jdbc.update("update orders_medication.med_reconciliation set state = ?, lines = ?::jsonb, completed_by = ?, completed_at = ?, updated_at = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?",
                r.state(), js(r.lines()), r.completedBy(), ts(r.completedAt()), ts(r.updatedAt()), t, r.id(), v) == 1;
    }
    @Override public Page<Reconciliation> pageRecon(String t, Set<String> scope, String patientId, String state, String cursor, int limit) {
        Map<String, String> f = new LinkedHashMap<>(); f.put("patient_id", patientId); f.put("state", state);
        return page("med_reconciliation", MR, this::recon, t, scope, f, cursor, limit, Reconciliation::createdAt, Reconciliation::id);
    }

    // ---- refill / renewal requests -----------------------------------------------------------------------------------------
    private static final String RR = "id, facility_id, patient_id, prescription_order_id, medication_name, kind, note, state, requested_by, decided_by, decided_at, deny_reason, created_at, updated_at, version";
    private RefillRequest refill(ResultSet rs, int n) throws SQLException {
        return new RefillRequest(rs.getString("id"), rs.getString("facility_id"), rs.getString("patient_id"), rs.getString("prescription_order_id"), rs.getString("medication_name"), rs.getString("kind"), rs.getString("note"),
                rs.getString("state"), rs.getString("requested_by"), rs.getString("decided_by"), ts(rs, "decided_at"), rs.getString("deny_reason"), ts(rs, "created_at"), ts(rs, "updated_at"), rs.getLong("version"));
    }
    @Override public void insertRefill(String t, RefillRequest r) {
        jdbc.update("insert into orders_medication.refill_request (tenant_id, " + RR + ") values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)", t, r.id(), r.facilityId(), r.patientId(), r.prescriptionOrderId(), r.medicationName(), r.kind(), r.note(),
                r.state(), r.requestedBy(), r.decidedBy(), ts(r.decidedAt()), r.denyReason(), ts(r.createdAt()), ts(r.updatedAt()), r.version());
    }
    @Override public Optional<RefillRequest> findRefill(String t, String id, boolean forUpdate) { return find("refill_request", RR, this::refill, t, id, forUpdate); }
    @Override public boolean updateRefill(String t, RefillRequest r, long v) {
        return jdbc.update("update orders_medication.refill_request set state = ?, decided_by = ?, decided_at = ?, deny_reason = ?, updated_at = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?",
                r.state(), r.decidedBy(), ts(r.decidedAt()), r.denyReason(), ts(r.updatedAt()), t, r.id(), v) == 1;
    }
    @Override public Page<RefillRequest> pageRefill(String t, Set<String> scope, String patientId, String state, String cursor, int limit) {
        Map<String, String> f = new LinkedHashMap<>(); f.put("patient_id", patientId); f.put("state", state);
        return page("refill_request", RR, this::refill, t, scope, f, cursor, limit, RefillRequest::createdAt, RefillRequest::id);
    }

    // ---- CDS rules -------------------------------------------------------------------------------------------------------
    private static final String CR = "id, facility_id, kind, name, severity, message, params::text as params, status, content_rev, created_by, updated_by, created_at, updated_at, version";
    private CdsRule rule(ResultSet rs, int n) throws SQLException {
        return new CdsRule(rs.getString("id"), rs.getString("facility_id"), rs.getString("kind"), rs.getString("name"), rs.getString("severity"), rs.getString("message"),
                json.readValue(rs.getString("params"), new TypeReference<LinkedHashMap<String, String>>() {}), rs.getString("status"), rs.getInt("content_rev"), rs.getString("created_by"), rs.getString("updated_by"),
                ts(rs, "created_at"), ts(rs, "updated_at"), rs.getLong("version"));
    }
    @Override public void insertRule(String t, CdsRule r) {
        jdbc.update("insert into orders_medication.cds_rule (tenant_id, " + CR.replace("params::text as params", "params") + ") values (?,?,?,?,?,?,?,?::jsonb,?,?,?,?,?,?,?)", t, r.id(), r.facilityId(), r.kind(), r.name(), r.severity(), r.message(),
                js(r.params()), r.status(), r.contentRev(), r.createdBy(), r.updatedBy(), ts(r.createdAt()), ts(r.updatedAt()), r.version());
    }
    @Override public Optional<CdsRule> findRule(String t, String id, boolean forUpdate) { return find("cds_rule", CR, this::rule, t, id, forUpdate); }
    @Override public boolean updateRule(String t, CdsRule r, long v) {
        return jdbc.update("update orders_medication.cds_rule set name = ?, severity = ?, message = ?, params = ?::jsonb, status = ?, content_rev = ?, updated_by = ?, updated_at = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?",
                r.name(), r.severity(), r.message(), js(r.params()), r.status(), r.contentRev(), r.updatedBy(), ts(r.updatedAt()), t, r.id(), v) == 1;
    }
    @Override public void insertRuleRevision(String t, CdsRule b, String actor, Instant at) {
        jdbc.update("insert into orders_medication.cds_rule_revision (tenant_id, rule_id, content_rev, snapshot, changed_by, changed_at) values (?,?,?,?::jsonb,?,?)", t, b.id(), b.contentRev(), js(b), actor, ts(at));
    }
    @Override public Page<CdsRule> pageRules(String t, Set<String> scope, String kind, String status, String cursor, int limit) {
        Map<String, String> f = new LinkedHashMap<>(); f.put("kind", kind); f.put("status", status);
        return page("cds_rule", CR, this::rule, t, scope, f, cursor, limit, CdsRule::createdAt, CdsRule::id);
    }
    @Override public List<CdsRule> activeRules(String t, String facilityId, String kind) {
        return jdbc.query("select " + CR + " from orders_medication.cds_rule where tenant_id = ? and facility_id = ? and kind = ? and status = 'active' order by created_at, id limit 200", this::rule, t, facilityId, kind);
    }

    // ---- settings -----------------------------------------------------------------------------------------------------------
    private static Setting setting(ResultSet rs, int n) throws SQLException { return new Setting(rs.getString("key"), rs.getInt("value_int"), rs.getString("set_by"), ts(rs, "updated_at"), rs.getLong("version")); }
    @Override public Optional<Setting> findSetting(String t, String key, boolean forUpdate) {
        List<Setting> r = jdbc.query("select key, value_int, set_by, updated_at, version from orders_medication.ordering_setting where tenant_id = ? and key = ?" + (forUpdate ? " for update" : ""), JdbcOrderingRepository::setting, t, key);
        return r.isEmpty() ? Optional.empty() : Optional.of(r.get(0));
    }
    @Override public List<Setting> settings(String t) { return jdbc.query("select key, value_int, set_by, updated_at, version from orders_medication.ordering_setting where tenant_id = ? order by key", JdbcOrderingRepository::setting, t); }
    @Override public void insertSetting(String t, Setting s) {
        jdbc.update("insert into orders_medication.ordering_setting (tenant_id, key, value_int, set_by, updated_at, version) values (?,?,?,?,?,?)", t, s.key(), s.valueInt(), s.setBy(), ts(s.updatedAt()), s.version());
    }
    @Override public boolean updateSetting(String t, Setting s, long v) {
        return jdbc.update("update orders_medication.ordering_setting set value_int = ?, set_by = ?, updated_at = ?, version = version + 1 where tenant_id = ? and key = ? and version = ?", s.valueInt(), s.setBy(), ts(s.updatedAt()), t, s.key(), v) == 1;
    }
    @Override public void insertSettingRevision(String t, Setting s) {
        jdbc.update("insert into orders_medication.ordering_setting_revision (tenant_id, key, revision, value_int, set_by, set_at) values (?,?,?,?,?,?)", t, s.key(), s.version(), s.valueInt(), s.setBy(), ts(s.updatedAt()));
    }
}
