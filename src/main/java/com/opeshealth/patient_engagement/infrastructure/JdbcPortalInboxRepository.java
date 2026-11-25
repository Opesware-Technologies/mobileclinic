package com.opeshealth.patient_engagement.infrastructure;

import com.opeshealth.patient_engagement.application.EngagementException;
import com.opeshealth.patient_engagement.application.PortalInboxService.Message;
import com.opeshealth.patient_engagement.application.PortalInboxService.Notification;
import com.opeshealth.patient_engagement.application.PortalInboxService.Page;
import com.opeshealth.patient_engagement.application.PortalInboxService.Repository;
import com.opeshealth.patient_engagement.application.PortalInboxService.ThreadMessage;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/** JdbcTemplate adapter; every statement filters by tenant explicitly AND runs under forced RLS. */
public class JdbcPortalInboxRepository implements Repository {
    private static final String M = "id, facility_id, patient_id, direction, subject, body, in_reply_to, sent_at, read_at,"
            + " (select string_agg(r.position || '|' || r.label, chr(31) order by r.position) from patient_engagement.portal_message_ref r where r.tenant_id = portal_message.tenant_id and r.message_id = portal_message.id) as refs,"
            + " (select concat_ws(chr(31), tr.status, tr.priority, coalesce(tr.assigned_actor, ''), coalesce(tr.note, ''), tr.triaged_by, to_char(tr.triaged_at at time zone 'UTC', 'YYYY-MM-DD\"T\"HH24:MI:SS.US\"Z\"'), tr.version) from patient_engagement.portal_message_triage tr"
            + "   where tr.tenant_id = portal_message.tenant_id and tr.message_id = portal_message.id) as triage";
    private static final RowMapper<Message> MAP = (rs, i) -> new Message(rs.getString("id"), rs.getString("facility_id"), rs.getString("patient_id"), rs.getString("direction"), rs.getString("subject"), rs.getString("body"),
            rs.getString("in_reply_to"), inst(rs, "sent_at"), inst(rs, "read_at"), refs(rs.getString("refs")), triage(rs.getString("triage")));

    private static List<com.opeshealth.patient_engagement.application.PortalInboxService.ItemRef> refs(String s) {
        if (s == null || s.isEmpty()) return List.of();
        List<com.opeshealth.patient_engagement.application.PortalInboxService.ItemRef> out = new ArrayList<>();
        for (String part : s.split("\u001f")) { int k = part.indexOf('|'); out.add(new com.opeshealth.patient_engagement.application.PortalInboxService.ItemRef(Integer.parseInt(part.substring(0, k)), part.substring(k + 1))); }
        return out;
    }

    private static com.opeshealth.patient_engagement.application.PortalInboxService.Triage triage(String s) {
        if (s == null) return null;
        String[] f = s.split("\u001f", -1);
        return new com.opeshealth.patient_engagement.application.PortalInboxService.Triage(f[0], f[1], f[2].isEmpty() ? null : f[2], f[3].isEmpty() ? null : f[3], f[4],
                Instant.parse(f[5]), Integer.parseInt(f[6]));
    }

    @Override
    public void insertRefs(String t, String messageId, List<com.opeshealth.patient_engagement.application.messaging.QuotedItems.Ref> refs) {
        for (int i = 0; i < refs.size(); i++) {
            var r = refs.get(i);
            jdbc.update("insert into patient_engagement.portal_message_ref (tenant_id, message_id, position, item_type, item_id, item_version, label) values (?,?,?,?,?,?,?)", t, messageId, i, r.type(), r.id(), r.version(), r.label());
        }
    }

    @Override
    public Optional<com.opeshealth.patient_engagement.application.messaging.QuotedItems.Ref> ref(String t, String messageId, int position) {
        return jdbc.query("select item_type, item_id, item_version, label from patient_engagement.portal_message_ref where tenant_id = ? and message_id = ? and position = ?",
                (rs, i) -> new com.opeshealth.patient_engagement.application.messaging.QuotedItems.Ref(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)), t, messageId, position).stream().findFirst();
    }

    @Override
    public boolean upsertTriage(String t, String messageId, com.opeshealth.patient_engagement.application.PortalInboxService.Triage tr, int expectedVersion) {
        if (expectedVersion == 0)
            return jdbc.update("insert into patient_engagement.portal_message_triage (tenant_id, message_id, status, priority, assigned_actor, note, triaged_by, triaged_at, version) values (?,?,?,?,?,?,?,?,1) on conflict do nothing",
                    t, messageId, tr.status(), tr.priority(), tr.assignedActor(), tr.note(), tr.triagedBy(), Timestamp.from(tr.triagedAt())) == 1;
        return jdbc.update("update patient_engagement.portal_message_triage set status = ?, priority = ?, assigned_actor = ?, note = ?, triaged_by = ?, triaged_at = ?, version = version + 1"
                + " where tenant_id = ? and message_id = ? and version = ?", tr.status(), tr.priority(), tr.assignedActor(), tr.note(), tr.triagedBy(), Timestamp.from(tr.triagedAt()), t, messageId, expectedVersion) == 1;
    }
    private final JdbcTemplate jdbc;

    public JdbcPortalInboxRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public Page<Notification> notifications(String t, String patientId, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select id, type, channel, message, status, created_at from patient_engagement.sms_log where tenant_id = ? and patient_id = ?");
        List<Object> args = new ArrayList<>(List.of(t, patientId));
        keyset(sql, args, cursor, "created_at");
        sql.append(" order by created_at desc, id desc limit ?");
        args.add(limit + 1);
        List<Notification> rows = jdbc.query(sql.toString(), (rs, i) -> new Notification(rs.getString("id"), rs.getString("type"), rs.getString("channel"), rs.getString("message"), rs.getString("status"),
                inst(rs, "created_at")), args.toArray());
        return page(rows, limit, n -> cursor(n.createdAt(), n.id()));
    }

    @Override
    public Page<Message> messages(String t, String patientId, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + M + " from patient_engagement.portal_message where tenant_id = ? and patient_id = ? and thread_scope = 'clinic'");
        List<Object> args = new ArrayList<>(List.of(t, patientId));
        return messagePage(sql, args, cursor, limit);
    }

    @Override
    public Page<Message> clinicInbox(String t, java.util.Set<String> scope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select " + M + " from patient_engagement.portal_message where tenant_id = ? and direction = 'patient_to_clinic' and thread_scope = 'clinic'");
        List<Object> args = new ArrayList<>(List.of(t));
        if (!scope.contains(com.opeshealth.platform.domain.TenantContext.ALL_FACILITIES)) {
            if (scope.isEmpty()) sql.append(" and 1 = 0");
            else { sql.append(" and facility_id in (").append(String.join(",", java.util.Collections.nCopies(scope.size(), "?"))).append(")"); args.addAll(scope); }
        }
        return messagePage(sql, args, cursor, limit);
    }

    private Page<Message> messagePage(StringBuilder sql, List<Object> args, String cursor, int limit) {
        keyset(sql, args, cursor, "sent_at");
        sql.append(" order by sent_at desc, id desc limit ?");
        args.add(limit + 1);
        return page(jdbc.query(sql.toString(), MAP, args.toArray()), limit, m -> cursor(m.sentAt(), m.id()));
    }

    @Override
    public Optional<Message> find(String t, String id) {
        return jdbc.query("select " + M + " from patient_engagement.portal_message where tenant_id = ? and id = ? and thread_scope = 'clinic'", MAP, t, id).stream().findFirst();
    }

    @Override
    public void insert(String t, Message m, String senderActor) {
        jdbc.update("insert into patient_engagement.portal_message (tenant_id, id, facility_id, patient_id, direction, subject, body, in_reply_to, sender_actor, sent_at) values (?,?,?,?,?,?,?,?,?,?)",
                t, m.id(), m.facilityId(), m.patientId(), m.direction(), m.subject(), m.body(), m.inReplyTo(), senderActor, Timestamp.from(m.sentAt()));
    }

    @Override
    public void markRead(String t, String id, Instant at) {
        jdbc.update("update patient_engagement.portal_message set read_at = ? where tenant_id = ? and id = ? and read_at is null", Timestamp.from(at), t, id);
    }

    private static final RowMapper<ThreadMessage> TMAP = (rs, i) -> new ThreadMessage(rs.getString("id"), rs.getString("facility_id"), rs.getString("patient_id"), rs.getString("enrolment_id"),
            rs.getString("direction"), rs.getString("body"), rs.getString("sender_actor"), rs.getString("share_kind"), rs.getString("share_ref"), inst(rs, "sent_at"), inst(rs, "read_at"));

    @Override
    public Page<ThreadMessage> thread(String t, String enrolmentId, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select id, facility_id, patient_id, enrolment_id, direction, body, sender_actor, share_kind, share_ref, sent_at, read_at from patient_engagement.portal_message "
                + "where tenant_id = ? and enrolment_id = ? and thread_scope = 'care_plan'");
        List<Object> args = new ArrayList<>(List.of(t, enrolmentId));
        keyset(sql, args, cursor, "sent_at");
        sql.append(" order by sent_at desc, id desc limit ?");
        args.add(limit + 1);
        return page(jdbc.query(sql.toString(), TMAP, args.toArray()), limit, m -> cursor(m.sentAt(), m.id()));
    }

    @Override
    public void insertThread(String t, ThreadMessage m) {
        jdbc.update("insert into patient_engagement.portal_message (tenant_id, id, facility_id, patient_id, direction, subject, body, sender_actor, sent_at, thread_scope, enrolment_id, share_kind, share_ref) "
                + "values (?,?,?,?,?,'Health Chat',?,?,?,'care_plan',?,?,?)", t, m.id(), m.facilityId(), m.patientId(), m.direction(), m.body(), m.senderActor(), Timestamp.from(m.sentAt()), m.enrolmentId(), m.shareKind(), m.shareRef());
    }

    @Override
    public int markThreadRead(String t, String enrolmentId, String direction, Instant at) {
        return jdbc.update("update patient_engagement.portal_message set read_at = ? where tenant_id = ? and enrolment_id = ? and thread_scope = 'care_plan' and direction = ? and read_at is null",
                Timestamp.from(at), t, enrolmentId, direction);
    }

    private static Instant inst(ResultSet rs, String c) throws SQLException { Timestamp ts = rs.getTimestamp(c); return ts == null ? null : ts.toInstant(); }

    private static void keyset(StringBuilder sql, List<Object> args, String cursor, String atCol) {
        if (cursor == null || cursor.isBlank()) return;
        try {
            String[] c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2);
            Instant at = Instant.parse(c[0]);
            sql.append(" and (").append(atCol).append(", id) < (?, ?)");
            args.add(Timestamp.from(at));
            args.add(c[1]);
        } catch (RuntimeException e) {
            throw new EngagementException(EngagementException.Kind.INVALID, "invalid cursor");
        }
    }

    private static String cursor(Instant at, String id) { return Base64.getUrlEncoder().withoutPadding().encodeToString((at + "|" + id).getBytes()); }

    private static <T> Page<T> page(List<T> rows, int limit, Function<T, String> cursorOf) {
        if (rows.size() <= limit) return new Page<>(rows, null);
        List<T> items = new ArrayList<>(rows.subList(0, limit));
        return new Page<>(items, cursorOf.apply(items.get(items.size() - 1)));
    }
}
