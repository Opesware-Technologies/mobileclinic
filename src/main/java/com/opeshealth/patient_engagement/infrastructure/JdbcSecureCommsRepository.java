package com.opeshealth.patient_engagement.infrastructure;

import com.opeshealth.patient_engagement.application.EngagementRepository.Page;
import com.opeshealth.patient_engagement.application.SecureCommsRepository;
import com.opeshealth.patient_engagement.domain.SecureComms.*;
import com.opeshealth.platform.domain.TenantContext;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/** JdbcTemplate adapter; every statement filters by tenant explicitly AND runs under forced RLS. */
public class JdbcSecureCommsRepository implements SecureCommsRepository {
    private static final String ON = "id, facility_id, role_label, staff_actor, staff_name, contact_note, starts_at, ends_at, recorded_by, recorded_at, retired_by, retired_at";
    private static final String TH = "id, facility_id, title, channel_id, created_by, created_at, closed_by, closed_at, version";
    private static final String ES = "id, facility_id, thread_id, oncall_entry_id, escalated_from, subject, paged_actor, paged_name, paged_by, paged_at, ack_by, ack_at, ack_note, version";
    private static final RowMapper<OnCall> ON_MAP = (rs, i) -> new OnCall(rs.getString("id"), rs.getString("facility_id"), rs.getString("role_label"), rs.getString("staff_actor"), rs.getString("staff_name"), rs.getString("contact_note"),
            rs.getTimestamp("starts_at").toInstant(), rs.getTimestamp("ends_at").toInstant(), rs.getString("recorded_by"), rs.getTimestamp("recorded_at").toInstant(), rs.getString("retired_by"), ts(rs.getTimestamp("retired_at")));
    private static final RowMapper<CommThread> TH_MAP = (rs, i) -> new CommThread(rs.getString("id"), rs.getString("facility_id"), rs.getString("title"), rs.getString("channel_id"), rs.getString("created_by"),
            rs.getTimestamp("created_at").toInstant(), rs.getString("closed_by"), ts(rs.getTimestamp("closed_at")), rs.getInt("version"));
    private static final RowMapper<Escalation> ES_MAP = (rs, i) -> new Escalation(rs.getString("id"), rs.getString("facility_id"), rs.getString("thread_id"), rs.getString("oncall_entry_id"), rs.getString("escalated_from"),
            rs.getString("subject"), rs.getString("paged_actor"), rs.getString("paged_name"), rs.getString("paged_by"), rs.getTimestamp("paged_at").toInstant(), rs.getString("ack_by"), ts(rs.getTimestamp("ack_at")), rs.getString("ack_note"), rs.getInt("version"));
    private final JdbcTemplate jdbc;

    public JdbcSecureCommsRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Instant ts(Timestamp t) { return t == null ? null : t.toInstant(); }

    private static void scope(StringBuilder sql, List<Object> args, Set<String> scope) {
        if (scope.contains(TenantContext.ALL_FACILITIES)) return;
        if (scope.isEmpty()) sql.append(" and facility_id is null");
        else { sql.append(" and (facility_id is null or facility_id in (").append(String.join(",", Collections.nCopies(scope.size(), "?"))).append("))"); args.addAll(scope); }
    }

    private static String cursor(Instant at, String id) { return Base64.getUrlEncoder().withoutPadding().encodeToString((at + "|" + id).getBytes()); }

    private static void keyset(StringBuilder sql, List<Object> args, String col, String cursor) {
        if (cursor == null || cursor.isBlank()) return;
        String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
        sql.append(" and (").append(col).append(", id) < (?, ?)");
        args.add(Timestamp.from(Instant.parse(c[0])));
        args.add(c[1]);
    }

    // ---- on-call ----
    @Override
    public void insertOnCall(String t, OnCall o) {
        jdbc.update("insert into patient_engagement.oncall_entry (tenant_id, " + ON + ") values (?,?,?,?,?,?,?,?,?,?,?,?,?)", t, o.id(), o.facilityId(), o.roleLabel(), o.staffActor(), o.staffName(), o.contactNote(),
                Timestamp.from(o.startsAt()), Timestamp.from(o.endsAt()), o.recordedBy(), Timestamp.from(o.recordedAt()), null, null);
    }

    @Override
    public Optional<OnCall> findOnCall(String t, String id) {
        return jdbc.query("select " + ON + " from patient_engagement.oncall_entry where tenant_id = ? and id = ?", ON_MAP, t, id).stream().findFirst();
    }

    @Override
    public boolean retireOnCall(String t, String id, String by, Instant at) {
        return jdbc.update("update patient_engagement.oncall_entry set retired_by = ?, retired_at = ? where tenant_id = ? and id = ? and retired_at is null", by, Timestamp.from(at), t, id) > 0;
    }

    @Override
    public List<OnCall> onCallAt(String t, Instant at, String roleLabel, Set<String> facilityScope) {
        StringBuilder sql = new StringBuilder("select " + ON + " from patient_engagement.oncall_entry where tenant_id = ? and retired_at is null and starts_at <= ? and ends_at > ?");
        List<Object> args = new ArrayList<>(List.of(t, Timestamp.from(at), Timestamp.from(at)));
        if (roleLabel != null) { sql.append(" and role_label = ?"); args.add(roleLabel); }
        scope(sql, args, facilityScope);
        sql.append(" order by role_label, starts_at, id limit 200");
        return jdbc.query(sql.toString(), ON_MAP, args.toArray());
    }

    // ---- threads ----
    @Override
    public void insertThread(String t, CommThread th, List<Member> members, Instant at) {
        jdbc.update("insert into patient_engagement.comm_thread (tenant_id, " + TH + ") values (?,?,?,?,?,?,?,?,?,?)", t, th.id(), th.facilityId(), th.title(), th.channelId(), th.createdBy(), Timestamp.from(th.createdAt()), null, null, th.version());
        for (Member m : members)
            jdbc.update("insert into patient_engagement.comm_thread_member (tenant_id, thread_id, actor_id, display_name, added_at) values (?,?,?,?,?)", t, th.id(), m.actorId(), m.displayName(), Timestamp.from(at));
    }

    @Override
    public Optional<CommThread> findThread(String t, String id) {
        return jdbc.query("select " + TH + " from patient_engagement.comm_thread where tenant_id = ? and id = ?", TH_MAP, t, id).stream().findFirst();
    }

    @Override
    public List<Member> members(String t, String threadId) {
        return jdbc.query("select actor_id, display_name from patient_engagement.comm_thread_member where tenant_id = ? and thread_id = ? order by actor_id", (rs, i) -> new Member(rs.getString(1), rs.getString(2)), t, threadId);
    }

    @Override
    public boolean closeThread(String t, String id, int version, String by, Instant at) {
        return jdbc.update("update patient_engagement.comm_thread set closed_by = ?, closed_at = ?, version = version + 1 where tenant_id = ? and id = ? and version = ? and closed_at is null", by, Timestamp.from(at), t, id, version) > 0;
    }

    @Override
    public Page<CommThread> threads(String t, String actorId, boolean all, Set<String> facilityScope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + TH + " from patient_engagement.comm_thread where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (!all) { sql.append(" and id in (select thread_id from patient_engagement.comm_thread_member where tenant_id = ? and actor_id = ?)"); args.add(t); args.add(actorId); }
        scope(sql, args, facilityScope);
        keyset(sql, args, "created_at", cursor);
        sql.append(" order by created_at desc, id desc limit ?");
        args.add(limit + 1);
        List<CommThread> rows = new ArrayList<>(jdbc.query(sql.toString(), TH_MAP, args.toArray()));
        String next = null;
        if (rows.size() > limit) { rows = new ArrayList<>(rows.subList(0, limit)); CommThread l = rows.get(rows.size() - 1); next = cursor(l.createdAt(), l.id()); }
        return new Page<>(rows, next);
    }

    // ---- escalations ----
    @Override
    public void insertEscalation(String t, Escalation e) {
        jdbc.update("insert into patient_engagement.escalation (tenant_id, " + ES + ") values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)", t, e.id(), e.facilityId(), e.threadId(), e.onCallEntryId(), e.escalatedFrom(), e.subject(), e.pagedActor(), e.pagedName(),
                e.pagedBy(), Timestamp.from(e.pagedAt()), null, null, null, e.version());
    }

    @Override
    public Optional<Escalation> findEscalation(String t, String id) {
        return jdbc.query("select " + ES + " from patient_engagement.escalation where tenant_id = ? and id = ?", ES_MAP, t, id).stream().findFirst();
    }

    @Override
    public boolean acknowledge(String t, String id, int version, String by, Instant at, String note) {
        return jdbc.update("update patient_engagement.escalation set ack_by = ?, ack_at = ?, ack_note = ?, version = version + 1 where tenant_id = ? and id = ? and version = ? and ack_at is null", by, Timestamp.from(at), note, t, id, version) > 0;
    }

    @Override
    public Page<Escalation> escalations(String t, Boolean acknowledged, String pagedActor, Set<String> facilityScope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + ES + " from patient_engagement.escalation where tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(t));
        if (acknowledged != null) sql.append(acknowledged ? " and ack_at is not null" : " and ack_at is null");
        if (pagedActor != null) { sql.append(" and paged_actor = ?"); args.add(pagedActor); }
        scope(sql, args, facilityScope);
        keyset(sql, args, "paged_at", cursor);
        sql.append(" order by paged_at desc, id desc limit ?");
        args.add(limit + 1);
        List<Escalation> rows = new ArrayList<>(jdbc.query(sql.toString(), ES_MAP, args.toArray()));
        String next = null;
        if (rows.size() > limit) { rows = new ArrayList<>(rows.subList(0, limit)); Escalation l = rows.get(rows.size() - 1); next = cursor(l.pagedAt(), l.id()); }
        return new Page<>(rows, next);
    }
}
