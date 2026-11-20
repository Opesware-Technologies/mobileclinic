package com.opeshealth.outpatient_clinical.infrastructure.handover;

import com.opeshealth.outpatient_clinical.application.handover.MobileNotesRepository;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;

public class JdbcMobileNotesRepository implements MobileNotesRepository {
    private static final String H = "id, facility_id, patient_id, patient_name, clinic_number, situation, background, assessment, recommendation, written_by, written_at, acknowledged_by, acknowledged_at, version";
    private static final String N = "id, facility_id, patient_id, patient_name, clinic_number, template, subjective, objective, assessment, plan, status, author, created_at, signed_at, version";
    private final JdbcTemplate jdbc;

    public JdbcMobileNotesRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Instant at(ResultSet rs, String c) throws SQLException { Timestamp t = rs.getTimestamp(c); return t == null ? null : t.toInstant(); }

    private static Handover handover(ResultSet rs, int n) throws SQLException {
        return new Handover(rs.getString("id"), rs.getString("facility_id"), rs.getString("patient_id"), rs.getString("patient_name"), rs.getString("clinic_number"),
                rs.getString("situation"), rs.getString("background"), rs.getString("assessment"), rs.getString("recommendation"), rs.getString("written_by"), at(rs, "written_at"),
                rs.getString("acknowledged_by"), at(rs, "acknowledged_at"), rs.getLong("version"));
    }

    private static ProgressNote note(ResultSet rs, int n) throws SQLException {
        return new ProgressNote(rs.getString("id"), rs.getString("facility_id"), rs.getString("patient_id"), rs.getString("patient_name"), rs.getString("clinic_number"),
                rs.getString("template"), rs.getString("subjective"), rs.getString("objective"), rs.getString("assessment"), rs.getString("plan"), rs.getString("status"),
                rs.getString("author"), at(rs, "created_at"), at(rs, "signed_at"), rs.getLong("version"));
    }

    @Override
    public Optional<Handover> findHandover(String t, String id) {
        return jdbc.query("select " + H + " from outpatient_clinical.shift_handover where tenant_id = ? and id = ?", JdbcMobileNotesRepository::handover, t, id).stream().findFirst();
    }

    @Override
    public void insertHandover(String t, Handover h) {
        jdbc.update("insert into outpatient_clinical.shift_handover (tenant_id, id, facility_id, patient_id, patient_name, clinic_number, situation, background, assessment, recommendation,"
                + " written_by, written_at, version) values (?,?,?,?,?,?,?,?,?,?,?,?,?)", t, h.id(), h.facilityId(), h.patientId(), h.patientName(), h.clinicNumber(), h.situation(),
                h.background(), h.assessment(), h.recommendation(), h.writtenBy(), Timestamp.from(h.writtenAt()), h.version());
    }

    @Override
    public boolean acknowledgeHandover(String t, String id, String actor, Instant at, long expected) {
        return jdbc.update("update outpatient_clinical.shift_handover set acknowledged_by = ?, acknowledged_at = ?, version = version + 1 where tenant_id = ? and id = ? and version = ?"
                + " and acknowledged_at is null", actor, Timestamp.from(at), t, id, expected) == 1;
    }

    @Override
    public List<Handover> listHandovers(String t, Set<String> facilityIds, Boolean open, Cursor after, int limit) {
        StringBuilder sql = new StringBuilder("select " + H + " from outpatient_clinical.shift_handover where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (facilityIds != null) {
            sql.append(" and (facility_id is null or facility_id = any (?))");
            args.add(facilityIds.toArray(new String[0]));
        }
        if (open != null) sql.append(open ? " and acknowledged_at is null" : " and acknowledged_at is not null");
        if (after != null) {
            sql.append(" and (written_at, id) < (?, ?)");
            args.add(Timestamp.from(after.at()));
            args.add(after.id());
        }
        sql.append(" order by written_at desc, id desc limit ?");
        args.add(limit);
        return jdbc.query(sql.toString(), JdbcMobileNotesRepository::handover, args.toArray());
    }

    @Override
    public Optional<ProgressNote> findNote(String t, String id) {
        return jdbc.query("select " + N + " from outpatient_clinical.progress_note where tenant_id = ? and id = ?", JdbcMobileNotesRepository::note, t, id).stream().findFirst();
    }

    @Override
    public void insertNote(String t, ProgressNote n) {
        jdbc.update("insert into outpatient_clinical.progress_note (tenant_id, id, facility_id, patient_id, patient_name, clinic_number, template, subjective, objective, assessment, plan,"
                + " status, author, created_at, version) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)", t, n.id(), n.facilityId(), n.patientId(), n.patientName(), n.clinicNumber(), n.template(),
                n.subjective(), n.objective(), n.assessment(), n.plan(), n.status(), n.author(), Timestamp.from(n.createdAt()), n.version());
    }

    @Override
    public boolean signNote(String t, String id, Instant at, long expected) {
        return jdbc.update("update outpatient_clinical.progress_note set status = 'signed', signed_at = ?, version = version + 1 where tenant_id = ? and id = ? and version = ? and status = 'draft'",
                Timestamp.from(at), t, id, expected) == 1;
    }

    @Override
    public boolean updateDraftNote(String t, String id, String template, String s, String o, String a, String p, long expected) {
        return jdbc.update("update outpatient_clinical.progress_note set template = ?, subjective = ?, objective = ?, assessment = ?, plan = ?, version = version + 1"
                + " where tenant_id = ? and id = ? and version = ? and status = 'draft'", template, s, o, a, p, t, id, expected) == 1;
    }

    @Override
    public List<ProgressNote> notesForPatient(String t, String patientId, int limit) {
        return jdbc.query("select " + N + " from outpatient_clinical.progress_note where tenant_id = ? and patient_id = ? order by created_at desc, id desc limit ?",
                JdbcMobileNotesRepository::note, t, patientId, limit);
    }
}
