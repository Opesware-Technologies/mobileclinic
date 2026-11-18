package com.opeshealth.device_interop.infrastructure;

import com.opeshealth.device_interop.application.DeviceInteropRepository;
import com.opeshealth.platform.domain.TenantContext;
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

public class JdbcDeviceInteropRepository implements DeviceInteropRepository {
    private final JdbcTemplate jdbc;

    public JdbcDeviceInteropRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }
    private static Instant inst(Timestamp t) { return t == null ? null : t.toInstant(); }
    private static Integer intOrNull(ResultSet rs, String c) throws SQLException { int v = rs.getInt(c); return rs.wasNull() ? null : v; }
    private static String cursorOf(Instant at, String id) { return Base64.getUrlEncoder().withoutPadding().encodeToString((at + "|" + id).getBytes()); }

    private static void keyset(StringBuilder sql, List<Object> args, String cursor, String col) {
        if (cursor == null || cursor.isBlank()) return;
        String[] c;
        try { c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2); args.add(Timestamp.from(Instant.parse(c[0]))); args.add(c[1]); }
        catch (RuntimeException e) { throw new IllegalArgumentException("invalid cursor"); }
        sql.insert(sql.indexOf("order by"), " and (" + col + ", id) < (?, ?) ");
    }

    private static void scope(StringBuilder sql, List<Object> args, Set<String> scope) {
        if (scope.contains(TenantContext.ALL_FACILITIES)) return;
        if (scope.isEmpty()) { sql.insert(sql.indexOf("order by"), " and facility_id is null "); return; }
        sql.insert(sql.indexOf("order by"), " and (facility_id is null or facility_id in (" + String.join(",", Collections.nCopies(scope.size(), "?")) + ")) ");
        args.addAll(scope);
    }

    private <T> Page<T> page(StringBuilder sql, List<Object> args, int limit, org.springframework.jdbc.core.RowMapper<T> m, java.util.function.Function<T, String> cur) {
        sql.append(" limit ?");
        args.add(limit + 1);
        List<T> rows = new ArrayList<>(jdbc.query(sql.toString(), m, args.toArray()));
        String next = null;
        if (rows.size() > limit) { rows = new ArrayList<>(rows.subList(0, limit)); next = cur.apply(rows.get(limit - 1)); }
        return new Page<>(rows, next);
    }

    // ---- lab interface ----
    private static final String MSG = "id, standard, control_id, sender, order_count, preliminary_count, parked_count, received_by_actor, received_at, partner_binding_id, partner_id";
    private static LabMessage msg(ResultSet rs, int i) throws SQLException {
        return new LabMessage(rs.getString("id"), rs.getString("standard"), rs.getString("control_id"), rs.getString("sender"), rs.getInt("order_count"), rs.getInt("preliminary_count"), rs.getInt("parked_count"),
                rs.getString("received_by_actor"), inst(rs.getTimestamp("received_at")), rs.getString("partner_binding_id"), rs.getLong("partner_id"));
    }

    @Override
    public Optional<java.util.Map.Entry<LabMessage, String>> findMessageByControlId(String t, long partnerId, String controlId) {
        return jdbc.query("select " + MSG + ", message_sha256 from diagnostics.lab_interface_message where tenant_id = ? and partner_id = ? and control_id = ?",
                (rs, i) -> java.util.Map.entry(msg(rs, i), rs.getString("message_sha256")), t, partnerId, controlId).stream().findFirst();
    }
    @Override public Optional<LabMessage> findMessage(String t, String id) { return jdbc.query("select " + MSG + " from diagnostics.lab_interface_message where tenant_id = ? and id = ?", JdbcDeviceInteropRepository::msg, t, id).stream().findFirst(); }

    @Override
    public void insertMessage(String t, LabMessage m, String sha) {
        jdbc.update("insert into diagnostics.lab_interface_message (tenant_id, id, standard, control_id, sender, message_sha256, partner_binding_id, partner_id, order_count, preliminary_count, parked_count, received_by_actor, received_at) values (?,?,?,?,?,?,?,?,?,?,?,?,?)",
                t, m.id(), m.standard(), m.controlId(), m.sender(), sha, m.partnerBindingId(), m.partnerId(), m.orderCount(), m.preliminaryCount(), m.parkedCount(), m.receivedBy(), ts(m.receivedAt()));
    }

    private static final String OR = "id, message_id, facility_id, accession, accession_source, patient_refs::text as patient_refs, results::text as results, state, park_reason, lab_order_id, resolved_by_actor, resolved_at, reject_reason, received_at, version, released_by_actor, released_at";
    private static OrderResult or(ResultSet rs, int i) throws SQLException {
        return new OrderResult(rs.getString("id"), rs.getString("message_id"), rs.getString("facility_id"), rs.getString("accession"), rs.getString("accession_source"), rs.getString("patient_refs"), rs.getString("results"),
                rs.getString("state"), rs.getString("park_reason"), rs.getString("lab_order_id"), rs.getString("resolved_by_actor"), inst(rs.getTimestamp("resolved_at")), rs.getString("reject_reason"),
                inst(rs.getTimestamp("received_at")), rs.getLong("version"), rs.getString("released_by_actor"), inst(rs.getTimestamp("released_at")));
    }

    @Override
    public void insertOrderResult(String t, OrderResult r) {
        jdbc.update("insert into diagnostics.lab_interface_order_result (tenant_id, id, message_id, facility_id, accession, accession_source, patient_refs, results, state, park_reason, lab_order_id, received_at, version) values (?,?,?,?,?,?,?::jsonb,?::jsonb,?,?,?,?,?)",
                t, r.id(), r.messageId(), r.facilityId(), r.accession(), r.accessionSource(), r.patientRefsJson(), r.resultsJson(), r.state(), r.parkReason(), r.labOrderId(), ts(r.receivedAt()), r.version());
    }

    @Override public Optional<OrderResult> findOrderResult(String t, String id, boolean forUpdate) { return jdbc.query("select " + OR + " from diagnostics.lab_interface_order_result where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), JdbcDeviceInteropRepository::or, t, id).stream().findFirst(); }
    @Override public List<OrderResult> orderResultsOfMessage(String t, String mid) { return jdbc.query("select " + OR + " from diagnostics.lab_interface_order_result where tenant_id = ? and message_id = ? order by received_at, id", JdbcDeviceInteropRepository::or, t, mid); }

    @Override
    public boolean saveOrderResult(String t, OrderResult b, OrderResult a) {
        return jdbc.update("update diagnostics.lab_interface_order_result set facility_id = ?, accession = ?, state = ?, park_reason = ?, lab_order_id = ?, resolved_by_actor = ?, resolved_at = ?, reject_reason = ?, released_by_actor = ?, released_at = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?",
                a.facilityId(), a.accession(), a.state(), a.parkReason(), a.labOrderId(), a.resolvedBy(), ts(a.resolvedAt()), a.rejectReason(), a.releasedBy(), ts(a.releasedAt()), t, a.id(), b.version()) == 1;
    }

    @Override
    public Page<OrderResult> orderResults(String t, String state, Set<String> fs, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + OR + " from diagnostics.lab_interface_order_result where tenant_id = ? order by received_at desc, id desc");
        List<Object> args = new ArrayList<>(List.of(t));
        if (state != null) { sql.insert(sql.indexOf("order by"), " and state = ? "); args.add(state); }
        scope(sql, args, fs);
        keyset(sql, args, cursor, "received_at");
        return page(sql, args, limit, JdbcDeviceInteropRepository::or, r -> cursorOf(r.receivedAt(), r.id()));
    }

    @Override
    public Page<LabMessage> messages(String t, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + MSG + " from diagnostics.lab_interface_message where tenant_id = ? order by received_at desc, id desc");
        List<Object> args = new ArrayList<>(List.of(t));
        keyset(sql, args, cursor, "received_at");
        return page(sql, args, limit, JdbcDeviceInteropRepository::msg, m -> cursorOf(m.receivedAt(), m.id()));
    }

    // ---- imaging ----
    private static final String IMG = "id, facility_id, patient_id, radiology_study_id, study_instance_uid, accession_number, modalities, started_at, description, number_of_series, number_of_instances, dicomweb_base_url, status, recorded_by_actor, recorded_at, updated_by_actor, updated_at, version";
    private static ImagingRef img(ResultSet rs, int i) throws SQLException {
        return new ImagingRef(rs.getString("id"), rs.getString("facility_id"), rs.getString("patient_id"), rs.getString("radiology_study_id"), rs.getString("study_instance_uid"), rs.getString("accession_number"), rs.getString("modalities"),
                inst(rs.getTimestamp("started_at")), rs.getString("description"), intOrNull(rs, "number_of_series"), intOrNull(rs, "number_of_instances"), rs.getString("dicomweb_base_url"), rs.getString("status"),
                rs.getString("recorded_by_actor"), inst(rs.getTimestamp("recorded_at")), rs.getString("updated_by_actor"), inst(rs.getTimestamp("updated_at")), rs.getLong("version"));
    }

    @Override
    public void insertImaging(String t, ImagingRef r) {
        jdbc.update("insert into diagnostics.imaging_study_ref (tenant_id, id, facility_id, patient_id, radiology_study_id, study_instance_uid, accession_number, modalities, started_at, description, number_of_series, number_of_instances, dicomweb_base_url, status, recorded_by_actor, recorded_at, updated_by_actor, updated_at, version) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                t, r.id(), r.facilityId(), r.patientId(), r.radiologyStudyId(), r.studyInstanceUid(), r.accessionNumber(), r.modalities(), ts(r.startedAt()), r.description(), r.numberOfSeries(), r.numberOfInstances(), r.dicomWebBaseUrl(), r.status(),
                r.recordedBy(), ts(r.recordedAt()), r.updatedBy(), ts(r.updatedAt()), r.version());
    }

    @Override public Optional<ImagingRef> findImaging(String t, String id, boolean u) { return jdbc.query("select " + IMG + " from diagnostics.imaging_study_ref where tenant_id = ? and id = ?" + (u ? " for update" : ""), JdbcDeviceInteropRepository::img, t, id).stream().findFirst(); }
    @Override public Optional<ImagingRef> findImagingByUid(String t, String uid) { return jdbc.query("select " + IMG + " from diagnostics.imaging_study_ref where tenant_id = ? and study_instance_uid = ?", JdbcDeviceInteropRepository::img, t, uid).stream().findFirst(); }

    @Override
    public boolean saveImaging(String t, ImagingRef b, ImagingRef a) {
        return jdbc.update("update diagnostics.imaging_study_ref set accession_number = ?, modalities = ?, started_at = ?, description = ?, number_of_series = ?, number_of_instances = ?, dicomweb_base_url = ?, status = ?, updated_by_actor = ?, updated_at = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?",
                a.accessionNumber(), a.modalities(), ts(a.startedAt()), a.description(), a.numberOfSeries(), a.numberOfInstances(), a.dicomWebBaseUrl(), a.status(), a.updatedBy(), ts(a.updatedAt()), t, a.id(), b.version()) == 1;
    }

    @Override
    public Page<ImagingRef> imaging(String t, String patientId, String status, Set<String> fs, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + IMG + " from diagnostics.imaging_study_ref where tenant_id = ? order by recorded_at desc, id desc");
        List<Object> args = new ArrayList<>(List.of(t));
        if (patientId != null) { sql.insert(sql.indexOf("order by"), " and patient_id = ? "); args.add(patientId); }
        if (status != null) { sql.insert(sql.indexOf("order by"), " and status = ? "); args.add(status); }
        scope(sql, args, fs);
        keyset(sql, args, cursor, "recorded_at");
        return page(sql, args, limit, JdbcDeviceInteropRepository::img, r -> cursorOf(r.recordedAt(), r.id()));
    }

    @Override public Optional<String> radiologyStudyPatient(String t, String id) { return jdbc.queryForList("select patient_id from diagnostics.radiology_study where tenant_id = ? and id = ?", String.class, t, id).stream().findFirst(); }

    // ---- remote monitoring ----
    private static final String DEV = "id, facility_id, patient_id, device_identifier, device_type, manufacturer, model, status, registered_by_actor, registered_at, updated_by_actor, updated_at, version";
    private static Device dev(ResultSet rs, int i) throws SQLException {
        return new Device(rs.getString("id"), rs.getString("facility_id"), rs.getString("patient_id"), rs.getString("device_identifier"), rs.getString("device_type"), rs.getString("manufacturer"), rs.getString("model"),
                rs.getString("status"), rs.getString("registered_by_actor"), inst(rs.getTimestamp("registered_at")), rs.getString("updated_by_actor"), inst(rs.getTimestamp("updated_at")), rs.getLong("version"));
    }

    @Override
    public void insertDevice(String t, Device d) {
        jdbc.update("insert into patient_engagement.rpm_device (tenant_id, id, facility_id, patient_id, device_identifier, device_type, manufacturer, model, status, registered_by_actor, registered_at, updated_by_actor, updated_at, version) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                t, d.id(), d.facilityId(), d.patientId(), d.deviceIdentifier(), d.deviceType(), d.manufacturer(), d.model(), d.status(), d.registeredBy(), ts(d.registeredAt()), d.updatedBy(), ts(d.updatedAt()), d.version());
    }

    @Override public Optional<Device> findDevice(String t, String id, boolean u) { return jdbc.query("select " + DEV + " from patient_engagement.rpm_device where tenant_id = ? and id = ?" + (u ? " for update" : ""), JdbcDeviceInteropRepository::dev, t, id).stream().findFirst(); }
    @Override public Optional<Device> findDeviceByIdentifier(String t, String ident) { return jdbc.query("select " + DEV + " from patient_engagement.rpm_device where tenant_id = ? and device_identifier = ?", JdbcDeviceInteropRepository::dev, t, ident).stream().findFirst(); }

    @Override
    public boolean saveDevice(String t, Device b, Device a) {
        return jdbc.update("update patient_engagement.rpm_device set manufacturer = ?, model = ?, status = ?, updated_by_actor = ?, updated_at = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?",
                a.manufacturer(), a.model(), a.status(), a.updatedBy(), ts(a.updatedAt()), t, a.id(), b.version()) == 1;
    }

    @Override
    public Page<Device> devices(String t, String patientId, Set<String> fs, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + DEV + " from patient_engagement.rpm_device where tenant_id = ? order by registered_at desc, id desc");
        List<Object> args = new ArrayList<>(List.of(t));
        if (patientId != null) { sql.insert(sql.indexOf("order by"), " and patient_id = ? "); args.add(patientId); }
        scope(sql, args, fs);
        keyset(sql, args, cursor, "registered_at");
        return page(sql, args, limit, JdbcDeviceInteropRepository::dev, d -> cursorOf(d.registeredAt(), d.id()));
    }

    @Override
    public boolean insertObservation(String t, StoredObservation o, String by, String bindingId) {
        return jdbc.update("insert into patient_engagement.rpm_observation (tenant_id, id, patient_id, device_id, source_system, source_value, status, loinc_code, value_num, value_num2, unit, effective_at, received_at, received_by_actor, partner_binding_id) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?) "
                + "on conflict (tenant_id, device_id, source_system, source_value) do nothing", t, o.id(), o.patientId(), o.deviceId(), o.sourceSystem(), o.sourceValue(), o.status(), o.loinc(), o.value(), o.value2(), o.unit(), ts(o.effectiveAt()), ts(o.receivedAt()), by, bindingId) == 1;
    }

    @Override
    public int pruneObservations(String t, String patientId, int keep) {
        return jdbc.update("delete from patient_engagement.rpm_observation where tenant_id = ? and patient_id = ? and id in (select id from patient_engagement.rpm_observation where tenant_id = ? and patient_id = ? order by effective_at desc, id desc offset ?)",
                t, patientId, t, patientId, keep);
    }

    private static StoredObservation obs(ResultSet rs, int i) throws SQLException {
        return new StoredObservation(rs.getString("id"), rs.getString("patient_id"), rs.getString("device_id"), rs.getString("source_system"), rs.getString("source_value"), rs.getString("status"), rs.getString("loinc_code"),
                rs.getBigDecimal("value_num"), rs.getBigDecimal("value_num2"), rs.getString("unit"), inst(rs.getTimestamp("effective_at")), inst(rs.getTimestamp("received_at")));
    }

    @Override
    public Page<StoredObservation> observations(String t, String patientId, String loinc, Instant from, Instant to, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select id, patient_id, device_id, source_system, source_value, status, loinc_code, value_num, value_num2, unit, effective_at, received_at from patient_engagement.rpm_observation where tenant_id = ? and patient_id = ? order by effective_at desc, id desc");
        List<Object> args = new ArrayList<>(List.of(t, patientId));
        if (loinc != null) { sql.insert(sql.indexOf("order by"), " and loinc_code = ? "); args.add(loinc); }
        if (from != null) { sql.insert(sql.indexOf("order by"), " and effective_at >= ? "); args.add(ts(from)); }
        if (to != null) { sql.insert(sql.indexOf("order by"), " and effective_at < ? "); args.add(ts(to)); }
        keyset(sql, args, cursor, "effective_at");
        return page(sql, args, limit, JdbcDeviceInteropRepository::obs, o -> cursorOf(o.effectiveAt(), o.id()));
    }

    // ---- partner bindings ----
    private static final String BND = "id, partner_id, channel, actor_id, facility_id, active, created_by_actor, created_at, updated_by_actor, updated_at, version";
    private static Binding bnd(ResultSet rs, int i) throws SQLException {
        return new Binding(rs.getString("id"), rs.getLong("partner_id"), rs.getString("channel"), rs.getString("actor_id"), rs.getString("facility_id"), rs.getBoolean("active"),
                rs.getString("created_by_actor"), inst(rs.getTimestamp("created_at")), rs.getString("updated_by_actor"), inst(rs.getTimestamp("updated_at")), rs.getLong("version"));
    }

    @Override
    public void insertBinding(String t, Binding b) {
        jdbc.update("insert into diagnostics.device_interop_partner_binding (tenant_id, id, partner_id, channel, actor_id, facility_id, active, created_by_actor, created_at, updated_by_actor, updated_at, version) values (?,?,?,?,?,?,?,?,?,?,?,?)",
                t, b.id(), b.partnerId(), b.channel(), b.actorId(), b.facilityId(), b.active(), b.createdBy(), ts(b.createdAt()), b.updatedBy(), ts(b.updatedAt()), b.version());
    }

    @Override public Optional<Binding> findBinding(String t, String id, boolean u) { return jdbc.query("select " + BND + " from diagnostics.device_interop_partner_binding where tenant_id = ? and id = ?" + (u ? " for update" : ""), JdbcDeviceInteropRepository::bnd, t, id).stream().findFirst(); }
    @Override public Optional<Binding> findActiveBinding(String t, String channel, String actor) { return jdbc.query("select " + BND + " from diagnostics.device_interop_partner_binding where tenant_id = ? and channel = ? and actor_id = ? and active", JdbcDeviceInteropRepository::bnd, t, channel, actor).stream().findFirst(); }
    @Override public List<Binding> activeBindings(String t, String channel) { return jdbc.query("select " + BND + " from diagnostics.device_interop_partner_binding where tenant_id = ? and channel = ? and active order by created_at, id limit 500", JdbcDeviceInteropRepository::bnd, t, channel); }

    @Override
    public boolean saveBinding(String t, Binding b, Binding a) {
        return jdbc.update("update diagnostics.device_interop_partner_binding set active = ?, updated_by_actor = ?, updated_at = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?",
                a.active(), a.updatedBy(), ts(a.updatedAt()), t, a.id(), b.version()) == 1;
    }

    @Override
    public Page<Binding> bindings(String t, String channel, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + BND + " from diagnostics.device_interop_partner_binding where tenant_id = ? order by created_at desc, id desc");
        List<Object> args = new ArrayList<>(List.of(t));
        if (channel != null) { sql.insert(sql.indexOf("order by"), " and channel = ? "); args.add(channel); }
        keyset(sql, args, cursor, "created_at");
        return page(sql, args, limit, JdbcDeviceInteropRepository::bnd, b -> cursorOf(b.createdAt(), b.id()));
    }
}
