package com.opeshealth.outpatient_clinical.infrastructure;

import com.opeshealth.outpatient_clinical.application.ConsultRepository;
import com.opeshealth.outpatient_clinical.application.OutpatientRepository.Page;
import com.opeshealth.outpatient_clinical.domain.RemoteConsult;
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

public class JdbcConsultRepository implements ConsultRepository {
    private static final String COLS = "id, facility_id, patient_id, patient_name, clinic_number, requesting_clinician, consultant_name, priority, status, reason, meeting_url, consultation_type, "
            + "duration_minutes, consultation_notes, follow_up_id, requested_at, completed_at, version";
    private final JdbcTemplate jdbc;

    public JdbcConsultRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }

    private static RemoteConsult map(ResultSet rs) throws SQLException {
        String type = rs.getString("consultation_type");
        int dur = rs.getInt("duration_minutes");
        Integer duration = rs.wasNull() ? null : dur;
        Timestamp done = rs.getTimestamp("completed_at");
        return new RemoteConsult(rs.getString("id"), rs.getString("facility_id"), rs.getString("patient_id"), rs.getString("patient_name"), rs.getString("clinic_number"),
                rs.getString("requesting_clinician"), rs.getString("consultant_name"), RemoteConsult.Priority.fromDb(rs.getString("priority")), RemoteConsult.Status.fromDb(rs.getString("status")),
                rs.getString("reason"), rs.getString("meeting_url"), type == null ? null : RemoteConsult.Type.fromDb(type), duration, rs.getString("consultation_notes"), rs.getString("follow_up_id"),
                rs.getTimestamp("requested_at").toInstant(), done == null ? null : done.toInstant(), rs.getLong("version"));
    }

    @Override
    public void insert(String t, RemoteConsult c, String createdBy) {
        jdbc.update("insert into outpatient_clinical.remote_consult (tenant_id, id, facility_id, patient_id, patient_name, clinic_number, requesting_clinician, consultant_name, priority, status, reason, "
                        + "meeting_url, consultation_type, duration_minutes, consultation_notes, follow_up_id, requested_at, completed_at, created_by, version) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                t, c.id(), c.facilityId(), c.patientId(), c.patientName(), c.clinicNumber(), c.requestingClinician(), c.consultantName(), c.priority().db(), c.status().db(), c.reason(), c.meetingUrl(),
                c.consultationType() == null ? null : c.consultationType().db(), c.durationMinutes(), c.consultationNotes(), c.followUpId(), ts(c.requestedAt()), ts(c.completedAt()), createdBy, c.version());
    }

    @Override
    public Optional<RemoteConsult> find(String t, String id) {
        return jdbc.query("select " + COLS + " from outpatient_clinical.remote_consult where tenant_id = ? and id = ?", (rs, i) -> map(rs), t, id).stream().findFirst();
    }

    @Override
    public Page<RemoteConsult> list(String t, RemoteConsult.Status status, String patientId, Set<String> scope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + COLS + " from outpatient_clinical.remote_consult where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (status != null) { sql.append(" and status = ?"); args.add(status.db()); }
        if (patientId != null && !patientId.isBlank()) { sql.append(" and patient_id = ?"); args.add(patientId); }
        if (!scope.contains(TenantContext.ALL_FACILITIES)) {
            if (scope.isEmpty()) sql.append(" and facility_id is null");
            else { sql.append(" and (facility_id is null or facility_id in (").append(String.join(",", Collections.nCopies(scope.size(), "?"))).append("))"); args.addAll(scope); }
        }
        if (cursor != null && !cursor.isBlank()) {
            String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
            sql.append(" and (requested_at, id) < (?, ?)");
            args.add(Timestamp.from(Instant.parse(c[0])));
            args.add(c[1]);
        }
        sql.append(" order by requested_at desc, id desc limit ?");
        args.add(limit + 1);
        List<RemoteConsult> rows = jdbc.query(sql.toString(), (rs, i) -> map(rs), args.toArray());
        if (rows.size() > limit) {
            RemoteConsult last = rows.get(limit - 1);
            String next = Base64.getUrlEncoder().withoutPadding().encodeToString((last.requestedAt() + "|" + last.id()).getBytes());
            return new Page<>(new ArrayList<>(rows.subList(0, limit)), next);
        }
        return new Page<>(rows, null);
    }

    @Override
    public void updateStatus(String t, String id, RemoteConsult.Status status, String notes, Integer duration, Instant at) {
        jdbc.update("update outpatient_clinical.remote_consult set status = ?, consultation_notes = coalesce(?, consultation_notes), duration_minutes = coalesce(?, duration_minutes), "
                        + "completed_at = case when ? then ? else completed_at end, updated_at = ?, version = version + 1 where tenant_id = ? and id = ?",
                status.db(), notes, duration, status == RemoteConsult.Status.COMPLETED, ts(at), ts(at), t, id);
    }
}
