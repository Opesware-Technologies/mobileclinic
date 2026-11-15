package com.opeshealth.inpatient_acute.infrastructure;

import com.opeshealth.inpatient_acute.application.W3InpatientRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcW3InpatientRepository implements W3InpatientRepository {
    private final JdbcTemplate jdbc;

    public JdbcW3InpatientRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }
    private static Instant inst(Timestamp t) { return t == null ? null : t.toInstant(); }

    @Override public void lockPatient(String t, String patientId) { jdbc.queryForObject("select pg_advisory_xact_lock(hashtextextended(?, 0))::text", String.class, t + "|admission|" + patientId); }

    @Override public Optional<String> activeAdmissionOf(String t, String patientId) {
        return jdbc.query("select id from inpatient_acute.admission where tenant_id = ? and patient_id = ? and status = 'admitted' limit 1", (rs, i) -> rs.getString(1), t, patientId).stream().findFirst();
    }
    @Override public int activeAdmissionCount(String t, String patientId) {
        Integer n = jdbc.queryForObject("select count(*) from inpatient_acute.admission where tenant_id = ? and patient_id = ? and status = 'admitted'", Integer.class, t, patientId);
        return n == null ? 0 : n;
    }
    @Override public int maxActivePerPatient(String t, String facilityId) {
        return jdbc.query("select max_active_per_patient from inpatient_acute.admission_policy where tenant_id = ? and facility_id = ?", (rs, i) -> rs.getInt(1), t, facilityId == null ? "" : facilityId).stream().findFirst().orElse(1);
    }
    @Override public void setMaxActivePerPatient(String t, String facilityId, int max, String by, Instant at) {
        jdbc.update("insert into inpatient_acute.admission_policy (tenant_id, facility_id, max_active_per_patient, set_by, set_at) values (?,?,?,?,?) on conflict (tenant_id, facility_id) do update set max_active_per_patient = excluded.max_active_per_patient, set_by = excluded.set_by, set_at = excluded.set_at",
                t, facilityId == null ? "" : facilityId, max, by, ts(at));
    }
    @Override public int activeAdmissionsInWard(String t, String wardId) {
        Integer n = jdbc.queryForObject("select count(*) from inpatient_acute.admission where tenant_id = ? and ward_id = ? and status = 'admitted'", Integer.class, t, wardId);
        return n == null ? 0 : n;
    }
    @Override public int bedsInWard(String t, String wardId) {
        Integer n = jdbc.queryForObject("select count(*) from inpatient_acute.bed where tenant_id = ? and ward_id = ?", Integer.class, t, wardId);
        return n == null ? 0 : n;
    }
    @Override public boolean moveAdmission(String t, String id, String wardId, String bedId, long v) {
        return jdbc.update("update inpatient_acute.admission set ward_id = ?, bed_id = ?, version = version + 1 where tenant_id = ? and id = ? and version = ? and status = 'admitted'", wardId, bedId, t, id, v) == 1;
    }

    @Override public List<WardRow> wardRows(String t, String facilityId) {
        return jdbc.query("select w.id, w.name, w.capacity, coalesce(array_agg(b.label order by b.label) filter (where b.label is not null), '{}') from inpatient_acute.ward w "
                + "left join inpatient_acute.bed b on b.tenant_id = w.tenant_id and b.ward_id = w.id where w.tenant_id = ? and w.facility_id is not distinct from ? group by w.id, w.name, w.capacity order by w.id",
                (rs, i) -> new WardRow(rs.getString(1), rs.getString(2), rs.getInt(3), Arrays.asList((String[]) rs.getArray(4).getArray())), t, facilityId);
    }
    @Override public void insertCensus(String t, Census c) {
        jdbc.update("insert into inpatient_acute.census_signoff (tenant_id, id, facility_id, reference, snapshot, snapshot_hash, signed_by_actor, signed_at) values (?,?,?,?,?::jsonb,?,?,?)",
                t, c.id(), c.facilityId() == null ? "" : c.facilityId(), c.reference(), c.snapshotJson(), c.snapshotHash(), c.signedBy(), ts(c.signedAt()));
    }
    @Override public Optional<Census> latestCensus(String t, String facilityId) {
        return jdbc.query("select id, facility_id, reference, snapshot::text, snapshot_hash, signed_by_actor, signed_at from inpatient_acute.census_signoff where tenant_id = ? and facility_id = ? order by signed_at desc, id desc limit 1",
                (rs, i) -> new Census(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), inst(rs.getTimestamp(7))), t, facilityId == null ? "" : facilityId).stream().findFirst();
    }

    @Override public void insertTransfer(String t, String facilityId, Transfer x) {
        jdbc.update("insert into inpatient_acute.bed_transfer (tenant_id, id, admission_id, facility_id, from_ward_id, from_bed_id, to_ward_id, to_bed_id, reason, transferred_by_actor, transferred_at) values (?,?,?,?,?,?,?,?,?,?,?)",
                t, x.id(), x.admissionId(), facilityId, x.fromWardId(), x.fromBedId(), x.toWardId(), x.toBedId(), x.reason(), x.by(), ts(x.at()));
    }
    @Override public List<Transfer> transfers(String t, String admissionId) {
        return jdbc.query("select id, admission_id, from_ward_id, from_bed_id, to_ward_id, to_bed_id, reason, transferred_by_actor, transferred_at from inpatient_acute.bed_transfer where tenant_id = ? and admission_id = ? order by transferred_at, id",
                (rs, i) -> new Transfer(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), inst(rs.getTimestamp(9))), t, admissionId);
    }

    private static final String RES = "id, facility_id, bed_id, patient_id, reason, reserved_by_actor, reserved_at, expires_at, status, closed_at, closed_by_actor, version";
    private static Reservation res(ResultSet rs, int i) throws SQLException {
        return new Reservation(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), inst(rs.getTimestamp(7)), inst(rs.getTimestamp(8)), rs.getString(9), inst(rs.getTimestamp(10)), rs.getString(11), rs.getLong(12));
    }
    @Override public void insertReservation(String t, Reservation r) {
        jdbc.update("insert into inpatient_acute.bed_reservation (tenant_id, id, facility_id, bed_id, patient_id, reason, reserved_by_actor, reserved_at, expires_at, status) values (?,?,?,?,?,?,?,?,?,'active')",
                t, r.id(), r.facilityId(), r.bedId(), r.patientId(), r.reason(), r.reservedBy(), ts(r.reservedAt()), ts(r.expiresAt()));
    }
    @Override public Optional<Reservation> findReservation(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + RES + " from inpatient_acute.bed_reservation where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), JdbcW3InpatientRepository::res, t, id).stream().findFirst();
    }
    @Override public Optional<Reservation> activeReservationOfBed(String t, String bedId, boolean forUpdate) {
        return jdbc.query("select " + RES + " from inpatient_acute.bed_reservation where tenant_id = ? and bed_id = ? and status = 'active'" + (forUpdate ? " for update" : ""), JdbcW3InpatientRepository::res, t, bedId).stream().findFirst();
    }
    @Override public boolean closeReservation(String t, String id, String status, String by, Instant at, long v) {
        return jdbc.update("update inpatient_acute.bed_reservation set status = ?, closed_at = ?, closed_by_actor = ?, version = version + 1 where tenant_id = ? and id = ? and version = ? and status = 'active'", status, ts(at), by, t, id, v) == 1;
    }
    private static void scope(StringBuilder sql, List<Object> args, Set<String> scope) {
        if (scope.contains("*")) return;
        if (scope.isEmpty()) { sql.append(" and facility_id is null"); return; }
        sql.append(" and (facility_id is null or facility_id in (").append(String.join(",", Collections.nCopies(scope.size(), "?"))).append("))");
        args.addAll(scope);
    }
    @Override public List<Reservation> lapsedReservations(String t, Instant now, Set<String> facilityScope) {
        StringBuilder sql = new StringBuilder("select " + RES + " from inpatient_acute.bed_reservation where tenant_id = ? and status = 'active' and expires_at <= ?");
        List<Object> args = new ArrayList<>(List.of(t, ts(now)));
        scope(sql, args, facilityScope);
        return jdbc.query(sql + " order by expires_at, id", JdbcW3InpatientRepository::res, args.toArray());
    }
    @Override public List<Reservation> reservations(String t, boolean activeOnly, Set<String> facilityScope) {
        StringBuilder sql = new StringBuilder("select " + RES + " from inpatient_acute.bed_reservation where tenant_id = ?" + (activeOnly ? " and status = 'active'" : ""));
        List<Object> args = new ArrayList<>(List.of(t));
        scope(sql, args, facilityScope);
        return jdbc.query(sql + " order by reserved_at desc, id limit 200", JdbcW3InpatientRepository::res, args.toArray());
    }

    @Override public void insertDischarge(String t, String facilityId, Discharge d) {
        jdbc.update("insert into inpatient_acute.discharge_summary (tenant_id, admission_id, facility_id, diagnosis, course, medication_reconciliation, procedures, condition, follow_up, referrals, alerts, signed_by_actor, signed_at) values (?,?,?,?,?,?,?,?,?,?,?,?,?)",
                t, d.admissionId(), facilityId, d.diagnosis(), d.course(), d.medicationReconciliation(), d.procedures(), d.condition(), d.followUp(), d.referrals(), d.alerts(), d.signedBy(), ts(d.signedAt()));
    }
    @Override public Optional<Discharge> findDischarge(String t, String admissionId) {
        return jdbc.query("select admission_id, diagnosis, course, medication_reconciliation, procedures, condition, follow_up, referrals, alerts, signed_by_actor, signed_at from inpatient_acute.discharge_summary where tenant_id = ? and admission_id = ?",
                (rs, i) -> new Discharge(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getString(9), rs.getString(10), inst(rs.getTimestamp(11))), t, admissionId).stream().findFirst();
    }
}
