package com.opeshealth.outpatient_clinical.infrastructure.worklist;

import com.opeshealth.outpatient_clinical.application.worklist.WorklistRepository;
import com.opeshealth.outpatient_clinical.domain.inbox.InboxTask.Priority;
import com.opeshealth.outpatient_clinical.domain.inbox.InboxTask.TaskType;
import com.opeshealth.outpatient_clinical.domain.worklist.WorklistItem;
import com.opeshealth.outpatient_clinical.domain.worklist.WorklistItem.*;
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
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/** Worklist view of outpatient_clinical.clinician_inbox_task (the legacy columns status/signed_* are kept in step by the table trigger). */
public class JdbcWorklistRepository implements WorklistRepository {
    private static final String T = "outpatient_clinical.clinician_inbox_task";
    private static final String COLS = "id, facility_id, task_type, priority, patient_id, assigned_clinician, summary_en, summary_fr, work_status, source_type, source_id, source_version,"
            + " origin, conversation_id, chat_message_id, acknowledged_at, acknowledged_by, started_at, started_by, completed_at, completed_by, completion_note, created_by, created_at, updated_at, version";
    private final JdbcTemplate jdbc;

    public JdbcWorklistRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }
    private static Instant in(ResultSet rs, String c) throws SQLException { Timestamp t = rs.getTimestamp(c); return t == null ? null : t.toInstant(); }

    private static WorklistItem map(ResultSet rs, int n) throws SQLException {
        return new WorklistItem(rs.getString("id"), rs.getString("facility_id"), TaskType.fromDb(rs.getString("task_type")), Priority.fromDb(rs.getString("priority")),
                rs.getString("patient_id"), rs.getString("assigned_clinician"), rs.getString("summary_en"), rs.getString("summary_fr"), Status.fromDb(rs.getString("work_status")),
                SourceType.fromDb(rs.getString("source_type")), rs.getString("source_id"), rs.getString("source_version"), Origin.fromDb(rs.getString("origin")),
                rs.getString("conversation_id"), rs.getString("chat_message_id"), in(rs, "acknowledged_at"), rs.getString("acknowledged_by"), in(rs, "started_at"), rs.getString("started_by"),
                in(rs, "completed_at"), rs.getString("completed_by"), rs.getString("completion_note"), rs.getString("created_by"), in(rs, "created_at"), in(rs, "updated_at"), rs.getLong("version"));
    }

    @Override
    public boolean insertIfAbsent(String t, WorklistItem x) {
        return jdbc.update("insert into " + T + " (tenant_id, id, facility_id, task_type, priority, patient_id, assigned_clinician, summary_en, summary_fr, status, work_status,"
                + " source_type, source_id, source_version, origin, conversation_id, chat_message_id, acknowledged_at, acknowledged_by, created_by, created_at, updated_at, version)"
                + " values (?,?,?,?,?,?,?,?,?,'pending',?,?,?,?,?,?,?,?,?,?,?,?,?)"
                + " on conflict (tenant_id, assigned_clinician, source_type, source_id) where source_type is not null and work_status in ('todo', 'in_progress') do nothing",
                t, x.id(), x.facilityId(), x.taskType().db(), x.priority().db(), x.patientId(), x.assignee(), x.summaryEn(), x.summaryFr(), x.status().db(),
                x.sourceType() == null ? null : x.sourceType().db(), x.sourceId(), x.sourceVersion(), x.origin().db(), x.conversationId(), x.chatMessageId(),
                ts(x.acknowledgedAt()), x.acknowledgedBy(), x.createdBy(), ts(x.createdAt()), ts(x.updatedAt()), x.version()) == 1;
    }

    @Override
    public Optional<WorklistItem> find(String t, String id) {
        return jdbc.query("select " + COLS + " from " + T + " where tenant_id = ? and id = ?", JdbcWorklistRepository::map, t, id).stream().findFirst();
    }

    @Override
    public Optional<WorklistItem> findOpen(String t, String assignee, SourceType st, String sid) {
        return jdbc.query("select " + COLS + " from " + T + " where tenant_id = ? and assigned_clinician = ? and source_type = ? and source_id = ? and work_status in ('todo', 'in_progress')",
                JdbcWorklistRepository::map, t, assignee, st.db(), sid).stream().findFirst();
    }

    @Override
    public void touch(String t, String id, String by, Instant at, String conversationId, String chatMessageId, Priority priority) {
        // priority only ever rises: critical > high > routine (Priority is declared most urgent first)
        String rank = "case %s when 'critical' then 0 when 'high' then 1 else 2 end";
        jdbc.update("update " + T + " set acknowledged_at = coalesce(acknowledged_at, ?), acknowledged_by = coalesce(acknowledged_by, ?),"
                + " conversation_id = coalesce(conversation_id, ?), chat_message_id = coalesce(chat_message_id, ?),"
                + " priority = case when ?::text is not null and " + rank.formatted("?::text") + " < " + rank.formatted("priority") + " then ?::text else priority end,"
                + " updated_at = ? where tenant_id = ? and id = ?",
                ts(at), by, conversationId, chatMessageId, priority == null ? null : priority.db(), priority == null ? null : priority.db(), priority == null ? null : priority.db(), ts(at), t, id);
    }

    @Override
    public boolean update(String t, WorklistItem x, long expected) {
        return jdbc.update("update " + T + " set work_status = ?, assigned_clinician = ?, acknowledged_at = ?, acknowledged_by = ?, started_at = ?, started_by = ?, completed_at = ?,"
                + " completed_by = ?, completion_note = ?, updated_at = ?, version = ? where tenant_id = ? and id = ? and version = ?",
                x.status().db(), x.assignee(), ts(x.acknowledgedAt()), x.acknowledgedBy(), ts(x.startedAt()), x.startedBy(), ts(x.completedAt()), x.completedBy(), x.completionNote(),
                ts(x.updatedAt()), x.version(), t, x.id(), expected) == 1;
    }

    @Override
    public Page pageMine(String t, String assignee, Filter f, Set<String> scope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + COLS + " from " + T + " where tenant_id = ? and assigned_clinician = ?");
        List<Object> args = new ArrayList<>(List.of(t, assignee));
        if (f.statuses() != null && !f.statuses().isEmpty()) {
            sql.append(" and work_status in (").append(String.join(",", Collections.nCopies(f.statuses().size(), "?"))).append(")");
            f.statuses().forEach(s -> args.add(s.db()));
        }
        if (f.sourceType() != null) { sql.append(" and source_type = ?"); args.add(f.sourceType().db()); }
        if (f.priority() != null) { sql.append(" and priority = ?"); args.add(f.priority().db()); }
        if (f.patientId() != null) { sql.append(" and patient_id = ?"); args.add(f.patientId()); }
        if (f.from() != null) { sql.append(" and created_at >= ?"); args.add(ts(f.from())); }
        if (f.to() != null) { sql.append(" and created_at < ?"); args.add(ts(f.to())); }
        if (!scope.contains(TenantContext.ALL_FACILITIES)) {
            if (scope.isEmpty()) sql.append(" and facility_id is null");
            else { sql.append(" and (facility_id is null or facility_id in (").append(String.join(",", Collections.nCopies(scope.size(), "?"))).append("))"); args.addAll(scope); }
        }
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
        List<WorklistItem> rows = new ArrayList<>(jdbc.query(sql.toString(), JdbcWorklistRepository::map, args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            WorklistItem last = rows.get(rows.size() - 1);
            next = Base64.getUrlEncoder().withoutPadding().encodeToString((last.createdAt() + "|" + last.id()).getBytes());
        }
        return new Page(rows, next);
    }

    @Override
    public void link(String t, String itemId, LinkType type, String refId, String actor, Instant at) {
        jdbc.update("insert into outpatient_clinical.worklist_item_link (tenant_id, id, item_id, link_type, ref_id, created_by, created_at) values (?,?,?,?,?,?,?)"
                + " on conflict (tenant_id, item_id, link_type, ref_id) do nothing", t, UUID.randomUUID().toString(), itemId, type.db(), refId, actor, ts(at));
    }

    @Override
    public List<Link> links(String t, String itemId) {
        return jdbc.query("select id, link_type, ref_id, created_by, created_at from outpatient_clinical.worklist_item_link where tenant_id = ? and item_id = ? order by created_at, id",
                (rs, n) -> new Link(rs.getString("id"), LinkType.fromDb(rs.getString("link_type")), rs.getString("ref_id"), rs.getString("created_by"), in(rs, "created_at")), t, itemId);
    }
}
