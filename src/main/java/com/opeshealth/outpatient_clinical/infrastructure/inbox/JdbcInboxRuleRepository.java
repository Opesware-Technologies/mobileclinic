package com.opeshealth.outpatient_clinical.infrastructure.inbox;

import com.opeshealth.outpatient_clinical.application.inbox.InboxRuleRepository;
import com.opeshealth.outpatient_clinical.domain.inbox.InboxRule;
import com.opeshealth.outpatient_clinical.domain.inbox.InboxRule.AssigneeMode;
import com.opeshealth.outpatient_clinical.domain.inbox.InboxTask.Priority;
import com.opeshealth.outpatient_clinical.domain.inbox.InboxTask.TaskType;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;

/** JDBC adapter of the inbox rule tables. RLS comes from the surrounding tenant transaction; the tenant is also in every predicate. */
public class JdbcInboxRuleRepository implements InboxRuleRepository {
    private static final String COLS = "event_type, task_type, priority, assignee_mode, assignee, summary_en, summary_fr, active, updated_by, updated_at, version";
    private final JdbcTemplate jdbc;

    public JdbcInboxRuleRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static InboxRule map(ResultSet rs, int n) throws SQLException {
        return new InboxRule(rs.getString("event_type"), TaskType.fromDb(rs.getString("task_type")), Priority.fromDb(rs.getString("priority")), AssigneeMode.fromDb(rs.getString("assignee_mode")),
                rs.getString("assignee"), rs.getString("summary_en"), rs.getString("summary_fr"), rs.getBoolean("active"), rs.getString("updated_by"), rs.getTimestamp("updated_at").toInstant(), rs.getLong("version"));
    }

    @Override public List<InboxRule> rules(String t) { return jdbc.query("select " + COLS + " from outpatient_clinical.clinician_inbox_rule where tenant_id = ? order by event_type limit 500", JdbcInboxRuleRepository::map, t); }

    @Override
    public Optional<InboxRule> find(String t, String eventType, boolean forUpdate) {
        return jdbc.query("select " + COLS + " from outpatient_clinical.clinician_inbox_rule where tenant_id = ? and event_type = ?" + (forUpdate ? " for update" : ""), JdbcInboxRuleRepository::map, t, eventType).stream().findFirst();
    }

    @Override
    public void insert(String t, InboxRule r) {
        jdbc.update("insert into outpatient_clinical.clinician_inbox_rule (tenant_id, " + COLS + ") values (?,?,?,?,?,?,?,?,?,?,?,?)", t, r.eventType(), r.taskType().db(), r.priority().db(),
                r.assigneeMode().db(), r.assignee(), r.summaryEn(), r.summaryFr(), r.active(), r.updatedBy(), Timestamp.from(r.updatedAt()), r.version());
    }

    @Override
    public boolean update(String t, InboxRule n, long expected) {
        return jdbc.update("update outpatient_clinical.clinician_inbox_rule set task_type = ?, priority = ?, assignee_mode = ?, assignee = ?, summary_en = ?, summary_fr = ?, active = ?, updated_by = ?, updated_at = ?, version = ? "
                + "where tenant_id = ? and event_type = ? and version = ?", n.taskType().db(), n.priority().db(), n.assigneeMode().db(), n.assignee(), n.summaryEn(), n.summaryFr(), n.active(), n.updatedBy(),
                Timestamp.from(n.updatedAt()), n.version(), t, n.eventType(), expected) == 1;
    }

    @Override
    public Optional<String> taskFor(String t, String eventType, String sourceId) {
        return jdbc.queryForList("select task_id from outpatient_clinical.clinician_inbox_task_source where tenant_id = ? and event_type = ? and source_id = ?", String.class, t, eventType, sourceId).stream().findFirst();
    }

    @Override
    public void linkSource(String t, String eventType, String sourceId, String taskId) {
        jdbc.update("insert into outpatient_clinical.clinician_inbox_task_source (tenant_id, event_type, source_id, task_id, created_at) values (?,?,?,?,now())", t, eventType, sourceId, taskId);
    }
}
