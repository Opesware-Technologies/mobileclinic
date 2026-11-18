package com.opeshealth.diagnostics.infrastructure;

import com.opeshealth.diagnostics.application.DiagnosticsRepository;
import com.opeshealth.diagnostics.domain.LabOrder;
import com.opeshealth.diagnostics.domain.RadiologyStudy;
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

public class JdbcDiagnosticsRepository implements DiagnosticsRepository {
    private final JdbcTemplate jdbc;

    public JdbcDiagnosticsRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }
    private static Instant inst(Timestamp t) { return t == null ? null : t.toInstant(); }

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
        Long used = jdbc.queryForObject("insert into diagnostics.sequence_counter (tenant_id, facility_id, name, year, next_value) values (?,?,?,?,?) "
                + "on conflict (tenant_id, facility_id, name, year) do update set next_value = diagnostics.sequence_counter.next_value + 1 returning next_value - 1",
                Long.class, t, facilityId == null ? "" : facilityId, name, year, start + 1);
        return used;
    }

    @Override
    public void raiseSequence(String t, String facilityId, String name, int year, long start, long nextAtLeast) {
        jdbc.update("insert into diagnostics.sequence_counter (tenant_id, facility_id, name, year, next_value) values (?,?,?,?,?) "
                + "on conflict (tenant_id, facility_id, name, year) do update set next_value = greatest(diagnostics.sequence_counter.next_value, excluded.next_value)",
                t, facilityId == null ? "" : facilityId, name, year, Math.max(start, nextAtLeast));
    }

    @Override
    public void importLab(String t, LabOrder o) {
        jdbc.update("insert into diagnostics.lab_order (tenant_id, id, facility_id, accession_number, patient_id, patient_name, clinic_number, test_category, test_name, specimen_type, specimen_status, urgency, "
                        + "clinical_indication, requested_by, requested_by_actor, requested_at, collected_at, received_at, completed_at, status, interpretation, performed_by, performed_by_actor, verified_by_actor, "
                        + "has_critical, cancel_reason, version, accession_legacy) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,true)",
                t, o.id(), o.facilityId(), o.accessionNumber(), o.patientId(), o.patientName(), o.clinicNumber(), o.category().db(), o.testName(), o.specimenType().db(), o.specimenStatus().db(), o.urgency().db(),
                o.clinicalIndication(), o.requestedBy(), o.requestedByActor(), ts(o.requestedAt()), ts(o.collectedAt()), ts(o.receivedAt()), ts(o.completedAt()), o.status().db(), o.interpretation(),
                o.performedBy(), o.performedByActor(), o.verifiedByActor(), o.hasCritical(), o.cancelReason(), 1L);
        for (int i = 0; i < o.results().size(); i++) {
            var r = o.results().get(i);
            jdbc.update("insert into diagnostics.lab_result (tenant_id, lab_order_id, position, facility_id, parameter, value, unit, reference_range, flag) values (?,?,?,?,?,?,?,?,?)",
                    t, o.id(), i, o.facilityId(), r.parameter(), r.value(), r.unit(), r.referenceRange(), r.flag() == null ? null : r.flag().db());
        }
        for (var n : o.notes()) {
            jdbc.update("insert into diagnostics.lab_order_note (tenant_id, lab_order_id, facility_id, note, noted_by, noted_at) values (?,?,?,?,?,?)", t, o.id(), o.facilityId(), n.text(), n.notedBy(), ts(n.notedAt()));
        }
    }

    @Override
    public Optional<LabOrder> findLabByAccession(String t, String facilityId, String accession) {
        return jdbc.query("select " + LAB + " from diagnostics.lab_order where tenant_id = ? and coalesce(facility_id, '') = ? and accession_number = ?", (rs, i) -> lab(rs, t), t, facilityId == null ? "" : facilityId, accession).stream().findFirst();
    }

    @Override
    public void importStudy(String t, RadiologyStudy s) {
        jdbc.update("insert into diagnostics.radiology_study (tenant_id, id, facility_id, study_number, patient_id, patient_name, study_type, body_part, ordered_at, ordered_by_actor, status, findings, interpretation, "
                        + "completed_by_actor, completed_at, version, source, legacy_source, number_legacy) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,'legacy-import','typescript-offline-app',true)",
                t, s.id(), s.facilityId(), s.studyNumber(), s.patientId(), s.patientName(), s.type().db(), s.bodyPart(), ts(s.orderedAt()), s.orderedByActor(), s.status().db(), s.findings(), s.interpretation(),
                s.completedByActor(), ts(s.completedAt()), 1L);
    }

    @Override
    public Optional<RadiologyStudy> findStudyByNumber(String t, String facilityId, String number) {
        return jdbc.query("select " + RAD + " from diagnostics.radiology_study where tenant_id = ? and coalesce(facility_id, '') = ? and study_number = ?", (rs, i) -> study(rs), t, facilityId == null ? "" : facilityId, number).stream().findFirst();
    }

    // ---- lab -------------------------------------------------------------------------------------------------------------
    @Override
    public void insertLab(String t, LabOrder o) {
        jdbc.update("insert into diagnostics.lab_order (tenant_id, id, facility_id, accession_number, patient_id, patient_name, clinic_number, test_category, test_name, specimen_type, specimen_status, urgency, "
                        + "clinical_indication, requested_by, requested_by_actor, requested_at, status, version) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                t, o.id(), o.facilityId(), o.accessionNumber(), o.patientId(), o.patientName(), o.clinicNumber(), o.category().db(), o.testName(), o.specimenType().db(), o.specimenStatus().db(), o.urgency().db(),
                o.clinicalIndication(), o.requestedBy(), o.requestedByActor(), ts(o.requestedAt()), o.status().db(), o.version());
    }

    private static final String LAB = "id, facility_id, accession_number, patient_id, patient_name, clinic_number, test_category, test_name, specimen_type, specimen_status, urgency, clinical_indication, requested_by, "
            + "requested_by_actor, requested_at, collected_at, received_at, completed_at, status, interpretation, performed_by, performed_by_actor, verified_by_actor, has_critical, cancel_reason, version";

    private LabOrder lab(ResultSet rs, String t) throws SQLException {
        String id = rs.getString("id");
        List<LabOrder.Result> results = jdbc.query("select parameter, value, unit, reference_range, flag from diagnostics.lab_result where tenant_id = ? and lab_order_id = ? order by position",
                (r, i) -> new LabOrder.Result(r.getString(1), r.getString(2), r.getString(3), r.getString(4), LabOrder.Flag.fromDb(r.getString(5))), t, id);
        List<LabOrder.Note> notes = jdbc.query("select note, noted_by, noted_at from diagnostics.lab_order_note where tenant_id = ? and lab_order_id = ? order by id",
                (r, i) -> new LabOrder.Note(r.getString(1), r.getString(2), r.getTimestamp(3).toInstant()), t, id);
        String interpretation = rs.getString("interpretation");
        boolean critical = rs.getBoolean("has_critical");
        // D1053: a released order that was corrected shows the CURRENT values; every earlier version stays readable in diagnostics.lab_result_version
        for (var v : jdbc.query("select kind, results::text, interpretation, has_critical from diagnostics.lab_result_version where tenant_id = ? and lab_order_id = ? and version_no > 1 order by version_no",
                (r, i) -> new String[] {r.getString(1), r.getString(2), r.getString(3), r.getString(4)}, t, id)) {
            if ("correction".equals(v[0])) { results = com.opeshealth.diagnostics.application.W3Json.results(v[1]); critical = "t".equals(v[3]) || "true".equals(v[3]); }
            if (v[2] != null) interpretation = v[2];
        }
        return new LabOrder(id, rs.getString("facility_id"), rs.getString("accession_number"), rs.getString("patient_id"), rs.getString("patient_name"), rs.getString("clinic_number"),
                LabOrder.Category.fromDb(rs.getString("test_category")), rs.getString("test_name"), LabOrder.SpecimenType.fromDb(rs.getString("specimen_type")),
                LabOrder.SpecimenStatus.fromDb(rs.getString("specimen_status")), LabOrder.Urgency.fromDb(rs.getString("urgency")), rs.getString("clinical_indication"), rs.getString("requested_by"),
                rs.getString("requested_by_actor"), rs.getTimestamp("requested_at").toInstant(), inst(rs.getTimestamp("collected_at")), inst(rs.getTimestamp("received_at")), inst(rs.getTimestamp("completed_at")),
                LabOrder.Status.fromDb(rs.getString("status")), results, interpretation, rs.getString("performed_by"), rs.getString("performed_by_actor"), rs.getString("verified_by_actor"),
                critical, rs.getString("cancel_reason"), notes, rs.getLong("version"));
    }

    @Override
    public Optional<LabOrder> findLab(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + LAB + " from diagnostics.lab_order where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), (rs, i) -> lab(rs, t), t, id).stream().findFirst();
    }

    @Override
    public boolean touchLab(String t, String id, long v) {
        return jdbc.update("update diagnostics.lab_order set version = version + 1 where tenant_id = ? and id = ? and version = ?", t, id, v) == 1;
    }

    @Override
    public boolean isLegacyAccession(String t, String id) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select coalesce((select accession_legacy from diagnostics.lab_order where tenant_id = ? and id = ?), false)", Boolean.class, t, id));
    }

    @Override
    public boolean saveLab(String t, LabOrder before, LabOrder a) {
        int n = jdbc.update("update diagnostics.lab_order set specimen_status = ?, collected_at = ?, received_at = ?, completed_at = ?, status = ?, interpretation = ?, performed_by = ?, performed_by_actor = ?, "
                        + "verified_by_actor = ?, has_critical = ?, cancel_reason = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?",
                a.specimenStatus().db(), ts(a.collectedAt()), ts(a.receivedAt()), ts(a.completedAt()), a.status().db(), a.interpretation(), a.performedBy(), a.performedByActor(), a.verifiedByActor(),
                a.hasCritical(), a.cancelReason(), t, a.id(), before.version());
        if (n == 0) return false;
        if (before.results().isEmpty() && !a.results().isEmpty()) {
            for (int i = 0; i < a.results().size(); i++) {
                var r = a.results().get(i);
                jdbc.update("insert into diagnostics.lab_result (tenant_id, lab_order_id, position, facility_id, parameter, value, unit, reference_range, flag) values (?,?,?,?,?,?,?,?,?)",
                        t, a.id(), i, a.facilityId(), r.parameter(), r.value(), r.unit(), r.referenceRange(), r.flag() == null ? null : r.flag().db());
            }
        }
        for (int i = before.notes().size(); i < a.notes().size(); i++) {
            var n2 = a.notes().get(i);
            jdbc.update("insert into diagnostics.lab_order_note (tenant_id, lab_order_id, facility_id, note, noted_by, noted_at) values (?,?,?,?,?,?)", t, a.id(), a.facilityId(), n2.text(), n2.notedBy(), ts(n2.notedAt()));
        }
        return true;
    }

    @Override
    public Page<LabOrder> labs(String t, String patientId, LabOrder.Status status, LabOrder.Urgency urgency, Set<String> facilityScope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + LAB + " from diagnostics.lab_order where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (patientId != null) { sql.append(" and patient_id = ?"); args.add(patientId); }
        if (status != null) { sql.append(" and status = ?"); args.add(status.db()); }
        if (urgency != null) { sql.append(" and urgency = ?"); args.add(urgency.db()); }
        scope(sql, args, facilityScope);
        keyset(sql, args, cursor, "requested_at");
        sql.append(" order by requested_at desc, id desc limit ?");
        args.add(limit + 1);
        List<LabOrder> rows = new ArrayList<>(jdbc.query(sql.toString(), (rs, i) -> lab(rs, t), args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            LabOrder last = rows.get(rows.size() - 1);
            next = cursorOf(last.requestedAt(), last.id());
        }
        return new Page<>(rows, next);
    }

    // ---- radiology -------------------------------------------------------------------------------------------------------
    @Override
    public void insertStudy(String t, RadiologyStudy s) {
        jdbc.update("insert into diagnostics.radiology_study (tenant_id, id, facility_id, study_number, patient_id, patient_name, study_type, body_part, ordered_at, ordered_by_actor, status, version) values (?,?,?,?,?,?,?,?,?,?,?,?)",
                t, s.id(), s.facilityId(), s.studyNumber(), s.patientId(), s.patientName(), s.type().db(), s.bodyPart(), ts(s.orderedAt()), s.orderedByActor(), s.status().db(), s.version());
    }

    private static final String RAD = "id, facility_id, study_number, patient_id, patient_name, study_type, body_part, ordered_at, ordered_by_actor, status, findings, interpretation, completed_by_actor, completed_at, version";

    private static RadiologyStudy study(ResultSet rs) throws SQLException {
        return new RadiologyStudy(rs.getString("id"), rs.getString("facility_id"), rs.getString("study_number"), rs.getString("patient_id"), rs.getString("patient_name"), RadiologyStudy.Type.fromDb(rs.getString("study_type")),
                rs.getString("body_part"), rs.getTimestamp("ordered_at").toInstant(), rs.getString("ordered_by_actor"), RadiologyStudy.Status.fromDb(rs.getString("status")), rs.getString("findings"),
                rs.getString("interpretation"), rs.getString("completed_by_actor"), inst(rs.getTimestamp("completed_at")), rs.getLong("version"));
    }

    @Override
    public Optional<RadiologyStudy> findStudy(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + RAD + " from diagnostics.radiology_study where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), (rs, i) -> study(rs), t, id).stream().findFirst();
    }

    @Override
    public boolean saveStudy(String t, RadiologyStudy before, RadiologyStudy a) {
        return jdbc.update("update diagnostics.radiology_study set status = ?, findings = ?, interpretation = ?, completed_by_actor = ?, completed_at = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?",
                a.status().db(), a.findings(), a.interpretation(), a.completedByActor(), ts(a.completedAt()), t, a.id(), before.version()) > 0;
    }

    @Override
    public Page<RadiologyStudy> studies(String t, String patientId, RadiologyStudy.Status status, Set<String> facilityScope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + RAD + " from diagnostics.radiology_study where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (patientId != null) { sql.append(" and patient_id = ?"); args.add(patientId); }
        if (status != null) { sql.append(" and status = ?"); args.add(status.db()); }
        scope(sql, args, facilityScope);
        keyset(sql, args, cursor, "ordered_at");
        sql.append(" order by ordered_at desc, id desc limit ?");
        args.add(limit + 1);
        List<RadiologyStudy> rows = new ArrayList<>(jdbc.query(sql.toString(), (rs, i) -> study(rs), args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            RadiologyStudy last = rows.get(rows.size() - 1);
            next = cursorOf(last.orderedAt(), last.id());
        }
        return new Page<>(rows, next);
    }
}
