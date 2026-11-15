package com.opeshealth.outpatient_clinical.infrastructure.inbox;

import com.opeshealth.outpatient_clinical.application.inbox.InboxRepository;
import com.opeshealth.outpatient_clinical.domain.inbox.InboxTask;
import com.opeshealth.outpatient_clinical.domain.inbox.InboxTask.*;
import com.opeshealth.platform.application.forms.FormRegister.Failure;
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

public class JdbcInboxRepository implements InboxRepository {
    private static final String COLS = "id, facility_id, task_code, task_type, priority, patient_id, assigned_clinician, summary_en, summary_fr, status, signed_by, signed_at, created_by, created_at, updated_at, version";
    private final JdbcTemplate jdbc;

    public JdbcInboxRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }

    private static InboxTask map(ResultSet rs, int n) throws SQLException {
        Timestamp signed = rs.getTimestamp("signed_at");
        return new InboxTask(rs.getString("id"), rs.getString("facility_id"), rs.getString("task_code"), TaskType.fromDb(rs.getString("task_type")), Priority.fromDb(rs.getString("priority")),
                rs.getString("patient_id"), rs.getString("assigned_clinician"), rs.getString("summary_en"), rs.getString("summary_fr"), Status.fromDb(rs.getString("status")),
                rs.getString("signed_by"), signed == null ? null : signed.toInstant(), rs.getString("created_by"), rs.getTimestamp("created_at").toInstant(), rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"));
    }

    @Override
    public void insert(String t, InboxTask x) {
        jdbc.update("insert into outpatient_clinical.clinician_inbox_task (tenant_id, " + COLS + ") values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                t, x.id(), x.facilityId(), x.taskCode(), x.taskType().db(), x.priority().db(), x.patientId(), x.assignedClinician(), x.summaryEn(), x.summaryFr(), x.status().db(),
                x.signedBy(), ts(x.signedAt()), x.createdBy(), ts(x.createdAt()), ts(x.updatedAt()), x.version());
    }

    @Override
    public Optional<InboxTask> find(String t, String id) {
        return jdbc.query("select " + COLS + " from outpatient_clinical.clinician_inbox_task where tenant_id = ? and id = ?", JdbcInboxRepository::map, t, id).stream().findFirst();
    }

    @Override
    public boolean update(String t, InboxTask x, long expected) {
        return jdbc.update("update outpatient_clinical.clinician_inbox_task set status = ?, signed_by = ?, signed_at = ?, updated_at = ?, version = ? where tenant_id = ? and id = ? and version = ?",
                x.status().db(), x.signedBy(), ts(x.signedAt()), ts(x.updatedAt()), x.version(), t, x.id(), expected) == 1;
    }

    private static void scope(StringBuilder sql, List<Object> args, Set<String> scope) {
        if (scope.contains(TenantContext.ALL_FACILITIES)) return;
        if (scope.isEmpty()) { sql.append(" and facility_id is null"); return; }
        sql.append(" and (facility_id is null or facility_id in (").append(String.join(",", Collections.nCopies(scope.size(), "?"))).append("))");
        args.addAll(scope);
    }

    @Override
    public Page page(String t, Filter f, Set<String> facilityScope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + COLS + " from outpatient_clinical.clinician_inbox_task where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (f.patientId() != null) { sql.append(" and patient_id = ?"); args.add(f.patientId()); }
        if (f.assignedClinician() != null) { sql.append(" and assigned_clinician = ?"); args.add(f.assignedClinician()); }
        if (f.status() != null) { sql.append(" and status = ?"); args.add(f.status().db()); }
        if (f.taskType() != null) { sql.append(" and task_type = ?"); args.add(f.taskType().db()); }
        scope(sql, args, facilityScope);
        if (cursor != null && !cursor.isBlank()) {
            try {
                String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
                args.add(Timestamp.from(Instant.parse(c[0])));
                args.add(c[1]);
            } catch (RuntimeException e) {
                throw new Failure(Failure.Kind.INVALID, "invalid cursor");
            }
            sql.append(" and (created_at, id) < (?, ?)");
        }
        sql.append(" order by created_at desc, id desc limit ?");
        args.add(limit + 1);
        List<InboxTask> rows = new ArrayList<>(jdbc.query(sql.toString(), JdbcInboxRepository::map, args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            InboxTask last = rows.get(rows.size() - 1);
            next = Base64.getUrlEncoder().withoutPadding().encodeToString((last.createdAt() + "|" + last.id()).getBytes());
        }
        return new Page(rows, next);
    }

    @Override
    public List<Count> counts(String t, Set<String> facilityScope) {
        StringBuilder sql = new StringBuilder("select task_type, status, count(*) as n from outpatient_clinical.clinician_inbox_task where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        scope(sql, args, facilityScope);
        sql.append(" group by task_type, status order by task_type, status");
        return jdbc.query(sql.toString(), (rs, n) -> new Count(rs.getString("task_type"), rs.getString("status"), rs.getLong("n")), args.toArray());
    }
}
