package com.opeshealth.inpatient_acute.infrastructure;

import com.opeshealth.inpatient_acute.application.InpatientRepository;
import com.opeshealth.inpatient_acute.domain.Inpatient.*;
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
import java.util.function.Function;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

public class JdbcInpatientRepository implements InpatientRepository {
    private final JdbcTemplate jdbc;

    public JdbcInpatientRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }
    private static Instant inst(Timestamp t) { return t == null ? null : t.toInstant(); }

    private static void scope(StringBuilder sql, List<Object> args, Set<String> scope) {
        if (scope.contains(TenantContext.ALL_FACILITIES)) return;
        if (scope.isEmpty()) { sql.append(" and facility_id is null"); return; }
        sql.append(" and (facility_id is null or facility_id in (").append(String.join(",", Collections.nCopies(scope.size(), "?"))).append("))");
        args.addAll(scope);
    }

    private static String enc(String s) { return Base64.getUrlEncoder().withoutPadding().encodeToString(s.getBytes()); }
    private static String dec(String s) { return new String(Base64.getUrlDecoder().decode(s)); }

    /** Time-descending keyset page; cursor = base64(instant|id). */
    private <T> Page<T> timePage(String sql, List<Object> args, String col, String cursor, int limit, RowMapper<T> m, Function<T, String> id, Function<T, Instant> at) {
        StringBuilder q = new StringBuilder(sql);
        if (cursor != null && !cursor.isBlank()) {
            String[] c = dec(cursor).split("\\|", 2);
            q.append(" and (").append(col).append(", id) < (?, ?)");
            args.add(Timestamp.from(Instant.parse(c[0])));
            args.add(c[1]);
        }
        q.append(" order by ").append(col).append(" desc, id desc limit ?");
        args.add(limit + 1);
        List<T> rows = new ArrayList<>(jdbc.query(q.toString(), m, args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            T last = rows.get(rows.size() - 1);
            next = enc(at.apply(last) + "|" + id.apply(last));
        }
        return new Page<>(rows, next);
    }

    /** Id-ascending keyset page. */
    private <T> Page<T> idPage(String sql, List<Object> args, String cursor, int limit, RowMapper<T> m, Function<T, String> id) {
        StringBuilder q = new StringBuilder(sql);
        if (cursor != null && !cursor.isBlank()) { q.append(" and id > ?"); args.add(dec(cursor)); }
        q.append(" order by id limit ?");
        args.add(limit + 1);
        List<T> rows = new ArrayList<>(jdbc.query(q.toString(), m, args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            next = enc(id.apply(rows.get(rows.size() - 1)));
        }
        return new Page<>(rows, next);
    }

    // ---- ward ------------------------------------------------------------------------------------------------------------
    private static final RowMapper<Ward> WARD = (rs, i) -> new Ward(rs.getString("id"), rs.getString("facility_id"), rs.getString("name"), WardCategory.fromDb(rs.getString("category")), rs.getInt("capacity"), rs.getLong("version"));

    @Override
    public void insertWard(String t, Ward w) {
        jdbc.update("insert into inpatient_acute.ward (tenant_id, id, facility_id, name, category, capacity, version) values (?,?,?,?,?,?,?)", t, w.id(), w.facilityId(), w.name(), w.category().db(), w.capacity(), w.version());
    }

    @Override
    public Optional<Ward> findWard(String t, String id) {
        return jdbc.query("select id, facility_id, name, category, capacity, version from inpatient_acute.ward where tenant_id = ? and id = ?", WARD, t, id).stream().findFirst();
    }

    @Override
    public Page<Ward> wards(String t, Set<String> facilityScope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select id, facility_id, name, category, capacity, version from inpatient_acute.ward where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        scope(sql, args, facilityScope);
        return idPage(sql.toString(), args, cursor, limit, WARD, Ward::id);
    }

    // ---- bed -------------------------------------------------------------------------------------------------------------
    private static final String BED = "id, facility_id, ward_id, label, status, current_admission_id, version";
    private static final RowMapper<Bed> BED_MAP = (rs, i) -> new Bed(rs.getString("id"), rs.getString("facility_id"), rs.getString("ward_id"), rs.getString("label"), BedStatus.fromDb(rs.getString("status")),
            rs.getString("current_admission_id"), rs.getLong("version"));

    @Override
    public void insertBed(String t, Bed b) {
        jdbc.update("insert into inpatient_acute.bed (tenant_id, id, facility_id, ward_id, label, status, current_admission_id, version) values (?,?,?,?,?,?,?,?)", t, b.id(), b.facilityId(), b.wardId(), b.label(), b.status().db(),
                b.currentAdmissionId(), b.version());
    }

    @Override
    public long countBeds(String t) {
        Long n = jdbc.queryForObject("select count(*) from inpatient_acute.bed where tenant_id = ?", Long.class, t);
        return n == null ? 0 : n;
    }

    @Override
    public Optional<Bed> findBed(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + BED + " from inpatient_acute.bed where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), BED_MAP, t, id).stream().findFirst();
    }

    @Override
    public boolean saveBed(String t, Bed before, Bed a) {
        return jdbc.update("update inpatient_acute.bed set status = ?, current_admission_id = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?", a.status().db(), a.currentAdmissionId(), t, a.id(), before.version()) > 0;
    }

    @Override
    public Page<Bed> beds(String t, String wardId, BedStatus status, Set<String> facilityScope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + BED + " from inpatient_acute.bed where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (wardId != null) { sql.append(" and ward_id = ?"); args.add(wardId); }
        if (status != null) { sql.append(" and status = ?"); args.add(status.db()); }
        scope(sql, args, facilityScope);
        return idPage(sql.toString(), args, cursor, limit, BED_MAP, Bed::id);
    }

    // ---- admission -------------------------------------------------------------------------------------------------------
    private static final String ADM = "id, facility_id, patient_id, patient_name, ward_id, bed_id, admitted_at, admitted_by, admitted_by_actor, provisional_diagnosis, status, discharged_at, discharged_by_actor, summary, version";
    private static Admission adm(ResultSet rs, int i) throws SQLException {
        return new Admission(rs.getString("id"), rs.getString("facility_id"), rs.getString("patient_id"), rs.getString("patient_name"), rs.getString("ward_id"), rs.getString("bed_id"),
                rs.getTimestamp("admitted_at").toInstant(), rs.getString("admitted_by"), rs.getString("admitted_by_actor"), rs.getString("provisional_diagnosis"), AdmissionStatus.fromDb(rs.getString("status")),
                inst(rs.getTimestamp("discharged_at")), rs.getString("discharged_by_actor"), rs.getString("summary"), rs.getLong("version"));
    }

    @Override
    public void insertAdmission(String t, Admission a) {
        jdbc.update("insert into inpatient_acute.admission (tenant_id, id, facility_id, patient_id, patient_name, ward_id, bed_id, admitted_at, admitted_by, admitted_by_actor, provisional_diagnosis, status, version) values (?,?,?,?,?,?,?,?,?,?,?,?,?)",
                t, a.id(), a.facilityId(), a.patientId(), a.patientName(), a.wardId(), a.bedId(), ts(a.admittedAt()), a.admittedBy(), a.admittedByActor(), a.provisionalDiagnosis(), a.status().db(), a.version());
    }

    @Override
    public void importAdmission(String t, Admission a) {
        jdbc.update("insert into inpatient_acute.admission (tenant_id, id, facility_id, patient_id, patient_name, ward_id, bed_id, admitted_at, admitted_by, admitted_by_actor, provisional_diagnosis, status, "
                        + "discharged_at, discharged_by_actor, summary, version) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                t, a.id(), a.facilityId(), a.patientId(), a.patientName(), a.wardId(), a.bedId(), ts(a.admittedAt()), a.admittedBy(), a.admittedByActor(), a.provisionalDiagnosis(), a.status().db(),
                ts(a.dischargedAt()), a.dischargedByActor(), a.summary(), 1L);
    }

    @Override
    public boolean bedLabelExists(String t, String wardId, String label) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from inpatient_acute.bed where tenant_id = ? and ward_id = ? and label = ?)", Boolean.class, t, wardId, label));
    }

    @Override
    public Optional<Admission> findAdmission(String t, String id, boolean forUpdate) {
        return jdbc.query("select " + ADM + " from inpatient_acute.admission where tenant_id = ? and id = ?" + (forUpdate ? " for update" : ""), JdbcInpatientRepository::adm, t, id).stream().findFirst();
    }

    @Override
    public boolean saveAdmission(String t, Admission before, Admission a) {
        return jdbc.update("update inpatient_acute.admission set status = ?, discharged_at = ?, discharged_by_actor = ?, summary = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?",
                a.status().db(), ts(a.dischargedAt()), a.dischargedByActor(), a.summary(), t, a.id(), before.version()) > 0;
    }

    @Override
    public Page<Admission> admissions(String t, String patientId, AdmissionStatus status, Set<String> facilityScope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + ADM + " from inpatient_acute.admission where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (patientId != null) { sql.append(" and patient_id = ?"); args.add(patientId); }
        if (status != null) { sql.append(" and status = ?"); args.add(status.db()); }
        scope(sql, args, facilityScope);
        return timePage(sql.toString(), args, "admitted_at", cursor, limit, JdbcInpatientRepository::adm, Admission::id, Admission::admittedAt);
    }

    // ---- nursing note ----------------------------------------------------------------------------------------------------
    private static final RowMapper<NursingNote> NOTE = (rs, i) -> new NursingNote(rs.getString("id"), rs.getString("facility_id"), rs.getString("admission_id"), rs.getString("nurse_name"), rs.getString("recorded_by_actor"),
            rs.getString("vitals_json"), rs.getString("observation"), rs.getString("interventions"), rs.getTimestamp("noted_at").toInstant());

    @Override
    public void insertNote(String t, NursingNote n) {
        jdbc.update("insert into inpatient_acute.nursing_note (tenant_id, id, facility_id, admission_id, nurse_name, recorded_by_actor, vitals_json, observation, interventions, noted_at) values (?,?,?,?,?,?,?::jsonb,?,?,?)",
                t, n.id(), n.facilityId(), n.admissionId(), n.nurseName(), n.recordedByActor(), n.vitalsJson(), n.observation(), n.interventions(), ts(n.notedAt()));
    }

    @Override
    public java.util.Optional<NursingNote> findNote(String t, String id) {
        return jdbc.query("select id, facility_id, admission_id, nurse_name, recorded_by_actor, vitals_json::text as vitals_json, observation, interventions, noted_at from inpatient_acute.nursing_note where tenant_id = ? and id = ?",
                NOTE, t, id).stream().findFirst();
    }

    @Override
    public Page<NursingNote> notes(String t, String admissionId, String cursor, int limit) {
        return timePage("select id, facility_id, admission_id, nurse_name, recorded_by_actor, vitals_json::text as vitals_json, observation, interventions, noted_at from inpatient_acute.nursing_note where tenant_id = ? and admission_id = ?",
                new ArrayList<>(List.of(t, admissionId)), "noted_at", cursor, limit, NOTE, NursingNote::id, NursingNote::notedAt);
    }

    // ---- icu flowsheet (append-only) -------------------------------------------------------------------------------------
    private static final String FLW = "id, facility_id, unit_type, bed_code, patient_id, patient_name, sofa_score, apache_ii_score, rass_sedation_score, ventilator_mode, fio2_pct, peep_cmh2o, nicu_phototherapy_active, kangaroo_mother_care, fluid_balance_ml_24h, recorded_by_actor, recorded_at";
    private static final RowMapper<Flowsheet> FLOWSHEET = (rs, i) -> new Flowsheet(rs.getString("id"), rs.getString("facility_id"), UnitType.fromDb(rs.getString("unit_type")), rs.getString("bed_code"),
            rs.getString("patient_id"), rs.getString("patient_name"), rs.getInt("sofa_score"), rs.getInt("apache_ii_score"), rs.getInt("rass_sedation_score"), VentilatorMode.fromDb(rs.getString("ventilator_mode")),
            rs.getInt("fio2_pct"), rs.getBigDecimal("peep_cmh2o").doubleValue(), rs.getBoolean("nicu_phototherapy_active"), rs.getBoolean("kangaroo_mother_care"), rs.getInt("fluid_balance_ml_24h"),
            rs.getString("recorded_by_actor"), rs.getTimestamp("recorded_at").toInstant());

    @Override
    public void insertFlowsheet(String t, Flowsheet f) {
        jdbc.update("insert into inpatient_acute.icu_flowsheet (tenant_id, " + FLW + ") values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                t, f.id(), f.facilityId(), f.unitType().db(), f.bedCode(), f.patientId(), f.patientName(), f.sofaScore(), f.apacheIiScore(), f.rassSedationScore(), f.ventilatorMode().db(),
                f.fio2Pct(), java.math.BigDecimal.valueOf(f.peepCmH2o()), f.nicuPhototherapyActive(), f.kangarooMotherCare(), f.fluidBalanceMl24h(), f.recordedByActor(), ts(f.recordedAt()));
    }

    @Override
    public java.util.Optional<Flowsheet> findFlowsheet(String t, String id) {
        return jdbc.query("select " + FLW + " from inpatient_acute.icu_flowsheet where tenant_id = ? and id = ?", FLOWSHEET, t, id).stream().findFirst();
    }

    @Override
    public Page<Flowsheet> flowsheets(String t, String patientId, UnitType unitType, Set<String> facilityScope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + FLW + " from inpatient_acute.icu_flowsheet where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (patientId != null) { sql.append(" and patient_id = ?"); args.add(patientId); }
        if (unitType != null) { sql.append(" and unit_type = ?"); args.add(unitType.db()); }
        scope(sql, args, facilityScope);
        return timePage(sql.toString(), args, "recorded_at", cursor, limit, FLOWSHEET, Flowsheet::id, Flowsheet::recordedAt);
    }
}
