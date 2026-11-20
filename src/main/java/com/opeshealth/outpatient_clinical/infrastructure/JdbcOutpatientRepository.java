package com.opeshealth.outpatient_clinical.infrastructure;

import com.opeshealth.outpatient_clinical.application.OutpatientRepository;
import com.opeshealth.outpatient_clinical.domain.Encounter;
import com.opeshealth.outpatient_clinical.domain.Encounter.ClinicianRole;
import com.opeshealth.outpatient_clinical.domain.FollowUp;
import com.opeshealth.outpatient_clinical.domain.Preconsult;
import com.opeshealth.outpatient_clinical.domain.TriageScoring.Acuity;
import com.opeshealth.outpatient_clinical.domain.TriageVitals;
import com.opeshealth.outpatient_clinical.domain.VitalSigns;
import com.opeshealth.platform.domain.TenantContext;
import java.math.BigDecimal;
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

public class JdbcOutpatientRepository implements OutpatientRepository {
    private final JdbcTemplate jdbc;

    public JdbcOutpatientRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    // ---- helpers ---------------------------------------------------------------------------------------------------
    /** C-10 columns of triage_vitals: the NEWS2 inputs and the stored evaluation. */
    static final String N2_COLS = "consciousness, on_supplemental_o2, o2_device, o2_flow_l_min, spo2_scale, pregnancy_status, news2_status, news2_reason, news2_score, news2_risk, "
            + "news2_trigger, news2_red_parameters, news2_responder, news2_response_time, news2_notified, news2_policy_version, news2_policy_label";

    /** The C-10 columns as typed nulls, for the encounter half of the vitals-history union (encounter vitals carry no NEWS2 inputs). */
    static final String N2_NULLS = "null::varchar, null::boolean, null::varchar, null::numeric, null::varchar, null::varchar, null::varchar, null::varchar, null::integer, null::varchar, "
            + "null::varchar, null::varchar, null::varchar, null::varchar, null::boolean, null::integer, null::varchar";

    private static Integer integer(ResultSet rs, String c) throws SQLException { int i = rs.getInt(c); return rs.wasNull() ? null : i; }
    private static Boolean bool(ResultSet rs, String c) throws SQLException { boolean b = rs.getBoolean(c); return rs.wasNull() ? null : b; }

    static com.opeshealth.outpatient_clinical.domain.News2Observations observations(ResultSet rs) throws SQLException {
        String c = rs.getString("consciousness"); Boolean o2 = bool(rs, "on_supplemental_o2"); String sc = rs.getString("spo2_scale"); String pg = rs.getString("pregnancy_status");
        if (c == null && o2 == null && sc == null && pg == null) return null;
        return new com.opeshealth.outpatient_clinical.domain.News2Observations(c, o2, rs.getString("o2_device"), dbl(rs, "o2_flow_l_min"), sc, pg);
    }

    static com.opeshealth.outpatient_clinical.domain.News2Outcome news2(ResultSet rs) throws SQLException {
        String st = rs.getString("news2_status");
        if (st == null) return null;
        String red = rs.getString("news2_red_parameters");
        return new com.opeshealth.outpatient_clinical.domain.News2Outcome(st, rs.getString("news2_reason"), integer(rs, "news2_score"), rs.getString("news2_risk"), rs.getString("news2_trigger"),
                red == null || red.isBlank() ? List.of() : List.of(red.split(",")), rs.getString("news2_responder"), rs.getString("news2_response_time"), rs.getBoolean("news2_notified"),
                integer(rs, "news2_policy_version"), rs.getString("news2_policy_label"));
    }

    private static BigDecimal bd(Double d) { return d == null ? null : BigDecimal.valueOf(d); }
    private static Double dbl(ResultSet rs, String c) throws SQLException { BigDecimal b = rs.getBigDecimal(c); return b == null ? null : b.doubleValue(); }

    private static VitalSigns vitals(ResultSet rs) throws SQLException {
        return new VitalSigns(dbl(rs, "systolic_bp"), dbl(rs, "diastolic_bp"), dbl(rs, "heart_rate"), dbl(rs, "respiratory_rate"), dbl(rs, "temperature_c"),
                dbl(rs, "spo2_percent"), dbl(rs, "blood_glucose_mg_dl"), dbl(rs, "weight_kg"));
    }

    private static void scope(StringBuilder sql, List<Object> args, Set<String> scope) {
        if (scope.contains(TenantContext.ALL_FACILITIES)) return;
        if (scope.isEmpty()) { sql.append(" and facility_id is null"); return; }
        sql.append(" and (facility_id is null or facility_id in (").append(String.join(",", Collections.nCopies(scope.size(), "?"))).append("))");
        args.addAll(scope);
    }

    private static String cursorOf(Instant at, String id) { return Base64.getUrlEncoder().withoutPadding().encodeToString((at + "|" + id).getBytes()); }

    private static void keyset(StringBuilder sql, List<Object> args, String cursor, String tsCol) {
        if (cursor == null || cursor.isBlank()) return;
        String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
        sql.append(" and (").append(tsCol).append(", id) < (?, ?)");
        args.add(Timestamp.from(Instant.parse(c[0])));
        args.add(c[1]);
    }

    // ---- preconsults + vitals ------------------------------------------------------------------------------------------
    @Override
    public void insertPreconsult(String t, Preconsult p) {
        jdbc.update("insert into outpatient_clinical.preconsult (tenant_id, id, facility_id, patient_id, patient_name, clinic_number, reason_for_visit, symptom_notes, duration_value, duration_unit, "
                        + "took_prior_medication, prior_medication_details, pain_score, triage_acuity, status, created_by, created_at, version) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                t, p.id(), p.facilityId(), p.patientId(), p.patientName(), p.clinicNumber(), p.reasonForVisit(), p.symptomNotes(), p.durationValue(), p.durationUnit().db(),
                p.tookPriorMedication(), p.priorMedicationDetails(), p.painScore(), p.acuity().db(), p.status().db(), p.createdBy(), Timestamp.from(p.createdAt()), p.version());
        for (int i = 0; i < p.symptoms().size(); i++) {
            jdbc.update("insert into outpatient_clinical.preconsult_symptom (tenant_id, preconsult_id, position, facility_id, symptom) values (?,?,?,?,?)", t, p.id(), i, p.facilityId(), p.symptoms().get(i));
        }
    }

    @Override
    public void insertVitals(String t, String facilityId, TriageVitals v) {
        VitalSigns s = v.vitals();
        var o = v.observations();
        var n = v.news2();
        jdbc.update("insert into outpatient_clinical.triage_vitals (tenant_id, id, facility_id, preconsult_id, patient_id, systolic_bp, diastolic_bp, heart_rate, respiratory_rate, temperature_c, "
                        + "spo2_percent, blood_glucose_mg_dl, weight_kg, acuity, recorded_by, recorded_at, " + N2_COLS + ") values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                t, v.id(), facilityId, v.preconsultId(), v.patientId(), bd(s.systolicBp()), bd(s.diastolicBp()), bd(s.heartRate()), bd(s.respiratoryRate()), bd(s.temperatureC()),
                bd(s.spO2Percent()), bd(s.bloodGlucoseMgDl()), bd(s.weightKg()), v.acuity().db(), v.recordedBy(), Timestamp.from(v.recordedAt()),
                o == null ? null : o.consciousness(), o == null ? null : o.onSupplementalO2(), o == null ? null : o.o2Device(), o == null ? null : bd(o.o2FlowLPerMin()),
                o == null ? null : o.spo2Scale(), o == null ? null : o.pregnancyStatus(),
                n == null ? null : n.status(), n == null ? null : n.reason(), n == null ? null : n.score(), n == null ? null : n.riskLevel(), n == null ? null : n.triggerCode(),
                n == null || n.redParameters().isEmpty() ? null : String.join(",", n.redParameters()), n == null ? null : n.responder(), n == null ? null : n.responseTime(),
                n != null && n.notified(), n == null ? null : n.policyVersion(), n == null ? null : n.policyLabel());
    }

    private static final String PRE_COLS = "id, facility_id, patient_id, patient_name, clinic_number, reason_for_visit, symptom_notes, duration_value, duration_unit, took_prior_medication, "
            + "prior_medication_details, pain_score, triage_acuity, status, created_by, created_at, version";

    private Preconsult mapPre(ResultSet rs, String tenant) throws SQLException {
        String id = rs.getString("id");
        List<String> symptoms = jdbc.queryForList("select symptom from outpatient_clinical.preconsult_symptom where tenant_id = ? and preconsult_id = ? order by position", String.class, tenant, id);
        return new Preconsult(id, rs.getString("facility_id"), rs.getString("patient_id"), rs.getString("patient_name"), rs.getString("clinic_number"), rs.getString("reason_for_visit"), symptoms,
                rs.getString("symptom_notes"), rs.getInt("duration_value"), Preconsult.DurationUnit.fromDb(rs.getString("duration_unit")), rs.getBoolean("took_prior_medication"),
                rs.getString("prior_medication_details"), rs.getInt("pain_score"), Acuity.valueOf(rs.getString("triage_acuity").toUpperCase()), Preconsult.Status.fromDb(rs.getString("status")),
                rs.getString("created_by"), rs.getTimestamp("created_at").toInstant(), rs.getLong("version"));
    }

    @Override
    public Optional<Preconsult> findPreconsult(String t, String id) {
        return jdbc.query("select " + PRE_COLS + " from outpatient_clinical.preconsult where tenant_id = ? and id = ?", (rs, i) -> mapPre(rs, t), t, id).stream().findFirst();
    }

    @Override
    public Optional<TriageVitals> findVitals(String t, String id) {
        return jdbc.query("select id, preconsult_id, patient_id, systolic_bp, diastolic_bp, heart_rate, respiratory_rate, temperature_c, spo2_percent, blood_glucose_mg_dl, weight_kg, acuity, recorded_by, recorded_at, " + N2_COLS + " "
                        + "from outpatient_clinical.triage_vitals where tenant_id = ? and id = ?",
                (rs, i) -> new TriageVitals(rs.getString("id"), rs.getString("preconsult_id"), rs.getString("patient_id"), vitals(rs), Acuity.valueOf(rs.getString("acuity").toUpperCase()),
                        rs.getString("recorded_by"), rs.getTimestamp("recorded_at").toInstant(), observations(rs), news2(rs)), t, id).stream().findFirst();
    }

    private Optional<TriageVitals> latestVitals(String t, String preconsultId) {
        return jdbc.query("select id, preconsult_id, patient_id, systolic_bp, diastolic_bp, heart_rate, respiratory_rate, temperature_c, spo2_percent, blood_glucose_mg_dl, weight_kg, acuity, recorded_by, recorded_at, " + N2_COLS + " "
                        + "from outpatient_clinical.triage_vitals where tenant_id = ? and preconsult_id = ? order by recorded_at desc, id desc limit 1",
                (rs, i) -> new TriageVitals(rs.getString("id"), rs.getString("preconsult_id"), rs.getString("patient_id"), vitals(rs), Acuity.valueOf(rs.getString("acuity").toUpperCase()),
                        rs.getString("recorded_by"), rs.getTimestamp("recorded_at").toInstant(), observations(rs), news2(rs)), t, preconsultId).stream().findFirst();
    }

    @Override
    public Page<QueueEntry> waitingQueue(String t, String text, Set<String> facilityScope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + PRE_COLS + " from outpatient_clinical.preconsult where tenant_id = ? and status = 'waiting'");
        List<Object> args = new ArrayList<>(List.of(t));
        scope(sql, args, facilityScope);
        if (text != null && !text.isBlank()) {
            // same fields as searchPreconsultQueue (E:1528), minus the patient's village (it lives in another module)
            String like = "%" + text.toLowerCase().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            sql.append(" and (lower(patient_name) like ? or lower(clinic_number) like ? or lower(patient_id) like ? or lower(id) like ? or lower(reason_for_visit) like ? "
                    + "or exists (select 1 from outpatient_clinical.preconsult_symptom s where s.tenant_id = preconsult.tenant_id and s.preconsult_id = preconsult.id and lower(s.symptom) like ?))");
            for (int i = 0; i < 6; i++) args.add(like);
        }
        keyset(sql, args, cursor, "created_at");
        sql.append(" order by created_at desc, id desc limit ?");
        args.add(limit + 1);
        List<Preconsult> rows = new ArrayList<>(jdbc.query(sql.toString(), (rs, i) -> mapPre(rs, t), args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            Preconsult last = rows.get(rows.size() - 1);
            next = cursorOf(last.createdAt(), last.id());
        }
        return new Page<>(rows.stream().map(p -> new QueueEntry(p, latestVitals(t, p.id()))).toList(), next);
    }

    @Override
    public int closeWaitingPreconsults(String t, String patientId, String encounterId) {
        return jdbc.update("update outpatient_clinical.preconsult set status = 'completed', closed_by_encounter_id = ?, version = version + 1 where tenant_id = ? and patient_id = ? and status = 'waiting'",
                encounterId, t, patientId);
    }

    // ---- encounters ------------------------------------------------------------------------------------------------------
    @Override
    public void insertEncounter(String t, Encounter e) {
        VitalSigns v = e.vitals();
        jdbc.update("insert into outpatient_clinical.encounter (tenant_id, id, facility_id, patient_id, patient_name, clinic_number, preconsult_id, clinician_actor_id, clinician_name, clinician_role, encounter_date, "
                        + "chief_complaint, examination_notes, primary_diagnosis, secondary_diagnosis, systolic_bp, diastolic_bp, heart_rate, respiratory_rate, temperature_c, spo2_percent, blood_glucose_mg_dl, weight_kg, "
                        + "follow_up_required, follow_up_date, follow_up_reason, encounter_notes, created_at) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                t, e.id(), e.facilityId(), e.patientId(), e.patientName(), e.clinicNumber(), e.preconsultId(), e.clinicianActorId(), e.clinicianName(), e.clinicianRole().db(), java.sql.Date.valueOf(e.date()),
                e.chiefComplaint(), e.examinationNotes(), e.primaryDiagnosis(), e.secondaryDiagnosis(), bd(v.systolicBp()), bd(v.diastolicBp()), bd(v.heartRate()), bd(v.respiratoryRate()), bd(v.temperatureC()),
                bd(v.spO2Percent()), bd(v.bloodGlucoseMgDl()), bd(v.weightKg()), e.followUpRequired(), e.followUpDate() == null ? null : java.sql.Date.valueOf(e.followUpDate()), e.followUpReason(),
                e.encounterNotes(), Timestamp.from(e.createdAt()));
        for (int i = 0; i < e.prescriptions().size(); i++) {
            var p = e.prescriptions().get(i);
            jdbc.update("insert into outpatient_clinical.encounter_prescription (tenant_id, encounter_id, position, facility_id, medication_id, medication_name, dosage, frequency, duration_days, quantity_dispensed, instructions) values (?,?,?,?,?,?,?,?,?,?,?)",
                    t, e.id(), i, e.facilityId(), p.medicationId(), p.medicationName(), p.dosage(), p.frequency(), p.durationDays(), p.quantityDispensed(), p.instructions());
        }
        for (int i = 0; i < e.labTests().size(); i++) {
            var l = e.labTests().get(i);
            jdbc.update("insert into outpatient_clinical.encounter_lab_test (tenant_id, encounter_id, position, facility_id, test_name, result, conducted_at, notes) values (?,?,?,?,?,?,?,?)",
                    t, e.id(), i, e.facilityId(), l.testName(), l.result(), Timestamp.from(l.conductedAt()), l.notes());
        }
    }

    private static final String ENC_COLS = "id, facility_id, patient_id, patient_name, clinic_number, preconsult_id, clinician_actor_id, clinician_name, clinician_role, encounter_date, chief_complaint, examination_notes, "
            + "primary_diagnosis, secondary_diagnosis, systolic_bp, diastolic_bp, heart_rate, respiratory_rate, temperature_c, spo2_percent, blood_glucose_mg_dl, weight_kg, follow_up_required, follow_up_date, follow_up_reason, "
            + "encounter_notes, created_at";

    private Encounter mapEnc(ResultSet rs, String t) throws SQLException {
        String id = rs.getString("id");
        var labs = jdbc.query("select test_name, result, conducted_at, notes from outpatient_clinical.encounter_lab_test where tenant_id = ? and encounter_id = ? order by position",
                (r, i) -> new Encounter.LabTest(r.getString(1), r.getString(2), r.getTimestamp(3).toInstant(), r.getString(4)), t, id);
        var rx = jdbc.query("select medication_id, medication_name, dosage, frequency, duration_days, quantity_dispensed, instructions from outpatient_clinical.encounter_prescription where tenant_id = ? and encounter_id = ? order by position",
                (r, i) -> new Encounter.PrescribedItem(r.getString(1), r.getString(2), r.getString(3), r.getString(4), r.getInt(5), r.getInt(6), r.getString(7)), t, id);
        java.sql.Date fu = rs.getDate("follow_up_date");
        return new Encounter(id, rs.getString("facility_id"), rs.getString("patient_id"), rs.getString("patient_name"), rs.getString("clinic_number"), rs.getString("preconsult_id"),
                rs.getString("clinician_actor_id"), rs.getString("clinician_name"), ClinicianRole.fromDb(rs.getString("clinician_role")), rs.getDate("encounter_date").toLocalDate(), rs.getString("chief_complaint"),
                rs.getString("examination_notes"), rs.getString("primary_diagnosis"), rs.getString("secondary_diagnosis"), vitals(rs), labs, rx, rs.getBoolean("follow_up_required"),
                fu == null ? null : fu.toLocalDate(), rs.getString("follow_up_reason"), rs.getString("encounter_notes"), rs.getTimestamp("created_at").toInstant());
    }

    @Override
    public Optional<Encounter> findEncounter(String t, String id) {
        return jdbc.query("select " + ENC_COLS + " from outpatient_clinical.encounter where tenant_id = ? and id = ?", (rs, i) -> mapEnc(rs, t), t, id).stream().findFirst();
    }

    private static final String VCOLS = "systolic_bp, diastolic_bp, heart_rate, respiratory_rate, temperature_c, spo2_percent, blood_glucose_mg_dl, weight_kg";

    @Override
    public Page<com.opeshealth.outpatient_clinical.domain.VitalsHistoryPoint> vitalsHistory(String t, String patientId, Set<String> facilityScope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select * from (");
        List<Object> args = new ArrayList<>();
        sql.append("select 'triage' as source, id, facility_id, patient_id, recorded_at as ts, recorded_by as by_who, 'triage' as by_role, " + VCOLS + ", " + N2_COLS
                + " from outpatient_clinical.triage_vitals where tenant_id = ? and patient_id = ?");
        args.add(t); args.add(patientId);
        scope(sql, args, facilityScope);
        sql.append(" union all select 'encounter', id, facility_id, patient_id, created_at, clinician_name, clinician_role, " + VCOLS + ", " + N2_NULLS
                + " from outpatient_clinical.encounter where tenant_id = ? and patient_id = ?");
        args.add(t); args.add(patientId);
        scope(sql, args, facilityScope);
        sql.append(") u where (systolic_bp is not null or diastolic_bp is not null or heart_rate is not null or respiratory_rate is not null or temperature_c is not null "
                + "or spo2_percent is not null or blood_glucose_mg_dl is not null or weight_kg is not null)");
        keyset(sql, args, cursor, "ts");
        sql.append(" order by ts desc, id desc limit ?");
        args.add(limit + 1);
        List<com.opeshealth.outpatient_clinical.domain.VitalsHistoryPoint> rows = new ArrayList<>(jdbc.query(sql.toString(), (rs, i) -> new com.opeshealth.outpatient_clinical.domain.VitalsHistoryPoint(
                rs.getString("source"), rs.getString("id"), rs.getString("facility_id"), rs.getString("patient_id"), vitals(rs), rs.getString("by_who"), rs.getString("by_role"),
                rs.getTimestamp("ts").toInstant(), observations(rs), news2(rs)), args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            var last = rows.get(rows.size() - 1);
            next = cursorOf(last.recordedAt(), last.id());
        }
        return new Page<>(rows, next);
    }

    @Override
    public Page<Encounter> encountersOfPatient(String t, String patientId, Set<String> facilityScope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + ENC_COLS + " from outpatient_clinical.encounter where tenant_id = ? and patient_id = ?");
        List<Object> args = new ArrayList<>(List.of(t, patientId));
        scope(sql, args, facilityScope);
        keyset(sql, args, cursor, "created_at");
        sql.append(" order by created_at desc, id desc limit ?");
        args.add(limit + 1);
        List<Encounter> rows = new ArrayList<>(jdbc.query(sql.toString(), (rs, i) -> mapEnc(rs, t), args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            Encounter last = rows.get(rows.size() - 1);
            next = cursorOf(last.createdAt(), last.id());
        }
        return new Page<>(rows, next);
    }

    // ---- follow-ups ------------------------------------------------------------------------------------------------------
    @Override
    public void insertFollowUp(String t, FollowUp f, String createdBy) {
        jdbc.update("insert into outpatient_clinical.follow_up (tenant_id, id, facility_id, patient_id, patient_name, patient_phone, encounter_id, origin, due_date, reason, assigned_staff, status, last_contacted_at, version) "
                        + "values (?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                t, f.id(), f.facilityId(), f.patientId(), f.patientName(), f.patientPhone(), f.encounterId(), f.origin().db(), java.sql.Date.valueOf(f.dueDate()), f.reason(), f.assignedStaff(), f.status().db(),
                f.lastContactedAt() == null ? null : Timestamp.from(f.lastContactedAt()), f.version());
        for (FollowUp.Note n : f.notes()) {
            jdbc.update("insert into outpatient_clinical.follow_up_note (tenant_id, follow_up_id, facility_id, note, noted_by, noted_at) values (?,?,?,?,?,?)", t, f.id(), f.facilityId(), n.text(), n.notedBy(), Timestamp.from(n.notedAt()));
        }
    }

    private static final String FU_COLS = "id, facility_id, patient_id, patient_name, patient_phone, encounter_id, origin, due_date, reason, assigned_staff, status, last_contacted_at, created_at, version";

    private FollowUp mapFu(ResultSet rs, String t) throws SQLException {
        String id = rs.getString("id");
        List<FollowUp.Note> notes = jdbc.query("select note, noted_by, noted_at from outpatient_clinical.follow_up_note where tenant_id = ? and follow_up_id = ? order by id",
                (r, i) -> new FollowUp.Note(r.getString(1), r.getString(2), r.getTimestamp(3).toInstant()), t, id);
        Timestamp lc = rs.getTimestamp("last_contacted_at");
        return new FollowUp(id, rs.getString("facility_id"), rs.getString("patient_id"), rs.getString("patient_name"), rs.getString("patient_phone"), rs.getString("encounter_id"),
                FollowUp.Origin.fromDb(rs.getString("origin")), rs.getDate("due_date").toLocalDate(), rs.getString("reason"), rs.getString("assigned_staff"), FollowUp.Status.fromDb(rs.getString("status")),
                lc == null ? null : lc.toInstant(), notes, rs.getLong("version"));
    }

    @Override
    public Optional<FollowUp> findFollowUp(String t, String id) {
        return jdbc.query("select " + FU_COLS + " from outpatient_clinical.follow_up where tenant_id = ? and id = ?", (rs, i) -> mapFu(rs, t), t, id).stream().findFirst();
    }

    @Override
    public Page<FollowUp> followUps(String t, FollowUp.Status status, Set<String> facilityScope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + FU_COLS + " from outpatient_clinical.follow_up where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (status != null) { sql.append(" and status = ?"); args.add(status.db()); }
        scope(sql, args, facilityScope);
        keyset(sql, args, cursor, "created_at");
        sql.append(" order by created_at desc, id desc limit ?");
        args.add(limit + 1);
        List<Object[]> raw = new ArrayList<>();
        List<FollowUp> rows = new ArrayList<>();
        jdbc.query(sql.toString(), rs -> {
            rows.add(mapFu(rs, t));
            raw.add(new Object[] {rs.getTimestamp("created_at").toInstant(), rs.getString("id")});
        }, args.toArray());
        String next = null;
        if (rows.size() > limit) {
            Object[] last = raw.get(limit - 1);
            next = cursorOf((Instant) last[0], (String) last[1]);
            return new Page<>(new ArrayList<>(rows.subList(0, limit)), next);
        }
        return new Page<>(rows, null);
    }

    @Override
    public void updateFollowUpStatus(String t, String id, FollowUp.Status status, Instant at, String note, String actor) {
        jdbc.update("update outpatient_clinical.follow_up set status = ?, last_contacted_at = ?, version = version + 1 where tenant_id = ? and id = ?", status.db(), Timestamp.from(at), t, id);
        if (note != null && !note.isBlank()) {
            String fac = jdbc.queryForObject("select facility_id from outpatient_clinical.follow_up where tenant_id = ? and id = ?", String.class, t, id);
            jdbc.update("insert into outpatient_clinical.follow_up_note (tenant_id, follow_up_id, facility_id, note, noted_by, noted_at) values (?,?,?,?,?,?)", t, id, fac, note.trim(), actor, Timestamp.from(at));
        }
    }

    @Override
    public boolean updateFollowUpStatusIfVersion(String t, String id, long expectedVersion, FollowUp.Status status, Instant at, String note, String actor) {
        int n = jdbc.update("update outpatient_clinical.follow_up set status = ?, last_contacted_at = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?", status.db(), Timestamp.from(at), t, id, expectedVersion);
        if (n == 0) return false;
        if (note != null && !note.isBlank()) {
            String fac = jdbc.queryForObject("select facility_id from outpatient_clinical.follow_up where tenant_id = ? and id = ?", String.class, t, id);
            jdbc.update("insert into outpatient_clinical.follow_up_note (tenant_id, follow_up_id, facility_id, note, noted_by, noted_at) values (?,?,?,?,?,?)", t, id, fac, note.trim(), actor, Timestamp.from(at));
        }
        return true;
    }

    @Override
    public void insertCarePlanFollowUp(String t, FollowUp f, String createdBy, String enrolmentId) {
        jdbc.update("insert into outpatient_clinical.follow_up (tenant_id, id, facility_id, patient_id, patient_name, patient_phone, encounter_id, origin, due_date, reason, assigned_staff, status, last_contacted_at, version, care_plan_enrolment_id) "
                        + "values (?,?,?,?,?,?,null,'care_plan',?,?,?,?,null,1,?)",
                t, f.id(), f.facilityId(), f.patientId(), f.patientName(), f.patientPhone(), java.sql.Date.valueOf(f.dueDate()), f.reason(), f.assignedStaff(), f.status().db(), enrolmentId);
        for (FollowUp.Note n : f.notes()) {
            jdbc.update("insert into outpatient_clinical.follow_up_note (tenant_id, follow_up_id, facility_id, note, noted_by, noted_at) values (?,?,?,?,?,?)", t, f.id(), f.facilityId(), n.text(), n.notedBy(), Timestamp.from(n.notedAt()));
        }
    }
}
