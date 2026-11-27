package com.opeshealth.patient_engagement.infrastructure;

import com.opeshealth.patient_engagement.application.EngagementException;
import com.opeshealth.patient_engagement.application.messaging.ClinicalMessagingRepository;
import com.opeshealth.platform.domain.TenantContext;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

/** JDBC adapter for clinical messaging; tenant filtered explicitly AND under forced RLS. No DELETE statements exist here. */
public class JdbcClinicalMessagingRepository implements ClinicalMessagingRepository {
    private static final String CONV = "id, facility_id, kind, title, patient_id, encounter_id, department, context_key, created_by, created_at, last_message_at, version";
    private static final String MSG = "id, conversation_id, facility_id, seq, sender_actor, sender_name, kind, body, priority, template, structured::text as structured, requires_ack, sent_at, "
            + "escalate_at, escalated_at, escalation_id, charted_note_id, charted_by, charted_at";
    private static final RowMapper<Conversation> CONV_MAP = (rs, i) -> conv(rs, "");
    private static final RowMapper<Member> MEM_MAP = (rs, i) -> new Member(rs.getString("actor_id"), rs.getString("display_name"), ts(rs.getTimestamp("joined_at")), rs.getString("joined_reason"), rs.getBoolean("muted"), ts(rs.getTimestamp("history_from")));

    private final JdbcTemplate jdbc;

    public JdbcClinicalMessagingRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private static Conversation conv(ResultSet rs, String p) throws SQLException {
        return new Conversation(rs.getString(p + "id"), rs.getString(p + "facility_id"), rs.getString(p + "kind"), rs.getString(p + "title"), rs.getString(p + "patient_id"),
                rs.getString(p + "encounter_id"), rs.getString(p + "department"), rs.getString(p + "context_key"), rs.getString(p + "created_by"), ts(rs.getTimestamp(p + "created_at")),
                ts(rs.getTimestamp(p + "last_message_at")), rs.getInt(p + "version"));
    }

    private static Instant ts(Timestamp t) { return t == null ? null : t.toInstant(); }
    private static Timestamp ts(Instant i) { return i == null ? null : Timestamp.from(i); }

    private static void scope(StringBuilder sql, List<Object> args, String col, Set<String> scope) {
        if (scope.contains(TenantContext.ALL_FACILITIES)) return;
        if (scope.isEmpty()) sql.append(" and ").append(col).append(" is null");
        else { sql.append(" and (").append(col).append(" is null or ").append(col).append(" in (").append(String.join(",", Collections.nCopies(scope.size(), "?"))).append("))"); args.addAll(scope); }
    }

    // ---- conversations ----
    @Override
    public void insertConversation(String t, Conversation c, List<Member> members) {
        jdbc.update("insert into patient_engagement.cm_conversation (tenant_id, " + CONV + ") values (?,?,?,?,?,?,?,?,?,?,?,?,?)", t, c.id(), c.facilityId(), c.kind(), c.title(),
                c.patientId(), c.encounterId(), c.department(), c.contextKey(), c.createdBy(), ts(c.createdAt()), ts(c.lastMessageAt()), c.version());
        for (Member m : members) addMember(t, c.id(), m);
    }

    @Override
    public Optional<Conversation> findConversation(String t, String id) {
        return jdbc.query("select " + CONV + " from patient_engagement.cm_conversation where tenant_id = ? and id = ?", CONV_MAP, t, id).stream().findFirst();
    }

    @Override
    public Optional<Conversation> findByContext(String t, String key) {
        return jdbc.query("select " + CONV + " from patient_engagement.cm_conversation where tenant_id = ? and context_key = ?", CONV_MAP, t, key).stream().findFirst();
    }

    @Override
    public List<Member> members(String t, String id) {
        return jdbc.query("select actor_id, display_name, joined_at, joined_reason, muted, history_from from patient_engagement.cm_member where tenant_id = ? and conversation_id = ? order by joined_at, actor_id", MEM_MAP, t, id);
    }

    @Override
    public void addMember(String t, String id, Member m) {
        jdbc.update("insert into patient_engagement.cm_member (tenant_id, conversation_id, actor_id, display_name, joined_at, joined_reason, muted, history_from) values (?,?,?,?,?,?,?,?) on conflict do nothing",
                t, id, m.actorId(), m.displayName(), ts(m.joinedAt()), m.joinedReason(), m.muted(), ts(m.historyFrom()));
    }

    @Override
    public void insertBreakGlass(String t, BreakGlass b) {
        jdbc.update("insert into patient_engagement.cm_break_glass (tenant_id, id, conversation_id, facility_id, patient_id, actor_id, actor_roles, purpose, accessed_at) values (?,?,?,?,?,?,?,?,?)",
                t, b.id(), b.conversationId(), b.facilityId(), b.patientId(), b.actorId(), b.actorRoles(), b.purpose(), ts(b.accessedAt()));
    }

    @Override
    public boolean bumpVersion(String t, String id, int expected) {
        return jdbc.update("update patient_engagement.cm_conversation set version = version + 1 where tenant_id = ? and id = ? and version = ?", t, id, expected) == 1;
    }

    @Override
    public boolean setMuted(String t, String id, String actor, boolean muted) {
        return jdbc.update("update patient_engagement.cm_member set muted = ? where tenant_id = ? and conversation_id = ? and actor_id = ?", muted, t, id, actor) == 1;
    }

    @Override
    public Page<Summary> conversations(String t, String actor, Set<String> facilityScope, String cursor, int limit) {
        StringBuilder sql = new StringBuilder("select c.*, mb.muted,"
                + " (select count(*) from patient_engagement.cm_message m where m.tenant_id = c.tenant_id and m.conversation_id = c.id and m.sender_actor <> ?"
                + "   and m.sent_at >= coalesce(mb.history_from, '-infinity'::timestamptz) and not exists (select 1 from patient_engagement.cm_receipt r where r.tenant_id = m.tenant_id and r.message_id = m.id and r.actor_id = ?)"
                + "   and not exists (select 1 from patient_engagement.cm_hidden h where h.tenant_id = m.tenant_id and h.message_id = m.id and h.actor_id = ?)) as unread,"
                + " (select count(*) from patient_engagement.cm_message m where m.tenant_id = c.tenant_id and m.conversation_id = c.id and m.sender_actor <> ? and m.priority <> 'routine' and m.sent_at >= coalesce(mb.history_from, '-infinity'::timestamptz)"
                + "   and not exists (select 1 from patient_engagement.cm_receipt r where r.tenant_id = m.tenant_id and r.message_id = m.id and r.actor_id = ?)) as unread_urgent,"
                + " (select m.sender_name || '|' || m.priority from patient_engagement.cm_message m where m.tenant_id = c.tenant_id and m.conversation_id = c.id and m.sent_at >= coalesce(mb.history_from, '-infinity'::timestamptz) order by m.seq desc limit 1) as last"
                + " from patient_engagement.cm_conversation c join patient_engagement.cm_member mb on mb.tenant_id = c.tenant_id and mb.conversation_id = c.id and mb.actor_id = ?"
                + " where c.tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(actor, actor, actor, actor, actor, actor, t));
        scope(sql, args, "c.facility_id", facilityScope);
        if (cursor != null && !cursor.isBlank()) {
            String[] c;
            try { c = new String(Base64.getUrlDecoder().decode(cursor)).split("\\|", 2); Instant.parse(c[0]); }
            catch (RuntimeException e) { throw new EngagementException(EngagementException.Kind.INVALID, "invalid cursor"); }
            if (c.length != 2) throw new EngagementException(EngagementException.Kind.INVALID, "invalid cursor");
            sql.append(" and (c.last_message_at, c.id) < (?, ?)");
            args.add(Timestamp.from(Instant.parse(c[0]))); args.add(c[1]);
        }
        sql.append(" order by c.last_message_at desc, c.id desc limit ?");
        args.add(limit + 1);
        List<Summary> rows = new ArrayList<>(jdbc.query(sql.toString(), (rs, i) -> {
            String last = rs.getString("last");
            String name = null, pr = null;
            if (last != null) { int k = last.lastIndexOf('|'); name = last.substring(0, k); pr = last.substring(k + 1); }
            return new Summary(conv(rs, ""), rs.getInt("unread"), rs.getInt("unread_urgent"), rs.getBoolean("muted"), name, pr);
        }, args.toArray()));
        String next = null;
        if (rows.size() > limit) {
            rows = new ArrayList<>(rows.subList(0, limit));
            Conversation l = rows.get(rows.size() - 1).conversation();
            next = Base64.getUrlEncoder().withoutPadding().encodeToString((l.lastMessageAt() + "|" + l.id()).getBytes());
        }
        return new Page<>(rows, next);
    }

    // ---- messages ----
    @Override
    public void insertMessage(String t, Message m, int attachmentCount) {
        jdbc.update("insert into patient_engagement.cm_message (tenant_id, id, conversation_id, facility_id, sender_actor, sender_name, kind, body, priority, template, structured, requires_ack, sent_at, escalate_at,"
                + " attachment_count, item_count) values (?,?,?,?,?,?,?,?,?,?,cast(? as jsonb),?,?,?,?,?)", t, m.id(), m.conversationId(), m.facilityId(), m.senderActor(), m.senderName(), m.kind(), m.body(), m.priority(),
                m.template(), m.structuredJson(), m.requiresAck(), ts(m.sentAt()), ts(m.escalateAt()), attachmentCount, m.items().size());
        for (ItemRef r : m.items())
            jdbc.update("insert into patient_engagement.cm_message_ref (tenant_id, message_id, position, item_type, item_id, item_version, label) values (?,?,?,?,?,?,?)",
                    t, m.id(), r.position(), r.type(), r.id(), r.version(), r.label());
        jdbc.update("update patient_engagement.cm_conversation set last_message_at = greatest(last_message_at, ?) where tenant_id = ? and id = ?", ts(m.sentAt()), t, m.conversationId());
    }

    private List<Message> withRefs(String t, List<Message> ms) {
        if (ms.isEmpty()) return ms;
        Map<String, List<ItemRef>> refs = new LinkedHashMap<>();
        List<Object> args = new ArrayList<>(List.of(t));
        args.addAll(ms.stream().map(Message::id).toList());
        jdbc.query("select message_id, position, item_type, item_id, item_version, label from patient_engagement.cm_message_ref where tenant_id = ? and message_id in ("
                + String.join(",", Collections.nCopies(ms.size(), "?")) + ") order by position", rs -> {
            refs.computeIfAbsent(rs.getString("message_id"), k -> new ArrayList<>()).add(new ItemRef(rs.getInt("position"), rs.getString("item_type"), rs.getString("item_id"), rs.getString("item_version"), rs.getString("label")));
        }, args.toArray());
        return ms.stream().map(m -> new Message(m.id(), m.conversationId(), m.facilityId(), m.seq(), m.senderActor(), m.senderName(), m.kind(), m.body(), m.priority(), m.template(),
                m.structuredJson(), m.requiresAck(), m.sentAt(), m.escalateAt(), m.escalatedAt(), m.escalationId(), m.chartedNoteId(), m.chartedBy(), m.chartedAt(),
                List.copyOf(refs.getOrDefault(m.id(), List.of())))).toList();
    }

    private static Message msg(ResultSet rs) throws SQLException {
        return new Message(rs.getString("id"), rs.getString("conversation_id"), rs.getString("facility_id"), rs.getLong("seq"), rs.getString("sender_actor"), rs.getString("sender_name"),
                rs.getString("kind"), rs.getString("body"), rs.getString("priority"), rs.getString("template"), rs.getString("structured"), rs.getBoolean("requires_ack"),
                ts(rs.getTimestamp("sent_at")), ts(rs.getTimestamp("escalate_at")), ts(rs.getTimestamp("escalated_at")), rs.getString("escalation_id"), rs.getString("charted_note_id"),
                rs.getString("charted_by"), ts(rs.getTimestamp("charted_at")), List.of());
    }

    @Override
    public Optional<Message> findMessage(String t, String id) {
        if (id == null || id.length() > 120) return Optional.empty();
        return withRefs(t, jdbc.query("select " + MSG + " from patient_engagement.cm_message where tenant_id = ? and id = ?", (rs, i) -> msg(rs), t, id)).stream().findFirst();
    }

    @Override
    public List<Message> messages(String t, String conversationId, String actor, Long beforeSeq, Long afterSeq, int limit) {
        StringBuilder sql = new StringBuilder("select " + MSG + " from patient_engagement.cm_message m where tenant_id = ? and conversation_id = ?"
                + " and not exists (select 1 from patient_engagement.cm_hidden h where h.tenant_id = m.tenant_id and h.message_id = m.id and h.actor_id = ?)"
                + " and m.sent_at >= coalesce((select mb.history_from from patient_engagement.cm_member mb where mb.tenant_id = m.tenant_id and mb.conversation_id = m.conversation_id"
                + " and mb.actor_id = ?), '-infinity'::timestamptz)");
        List<Object> args = new ArrayList<>(List.of(t, conversationId, actor, actor));
        if (beforeSeq != null) { sql.append(" and seq < ?"); args.add(beforeSeq); }
        if (afterSeq != null) { sql.append(" and seq > ?"); args.add(afterSeq); }
        sql.append(" order by seq desc limit ?");
        args.add(limit);
        return withRefs(t, jdbc.query(sql.toString(), (rs, i) -> msg(rs), args.toArray()));
    }

    @Override
    public List<Receipt> receipts(String t, List<String> ids) {
        if (ids.isEmpty()) return List.of();
        List<Object> args = new ArrayList<>(List.of(t));
        args.addAll(ids);
        return jdbc.query("select message_id, actor_id, read_at, ack_at, ack_name from patient_engagement.cm_receipt where tenant_id = ? and message_id in ("
                + String.join(",", Collections.nCopies(ids.size(), "?")) + ") order by read_at", (rs, i) -> new Receipt(rs.getString("message_id"), rs.getString("actor_id"),
                ts(rs.getTimestamp("read_at")), ts(rs.getTimestamp("ack_at")), rs.getString("ack_name")), args.toArray());
    }

    @Override
    public int markRead(String t, String conversationId, String actor, Instant at) {
        return jdbc.update("insert into patient_engagement.cm_receipt (tenant_id, message_id, actor_id, read_at) select m.tenant_id, m.id, ?, ? from patient_engagement.cm_message m"
                + " where m.tenant_id = ? and m.conversation_id = ? and m.sent_at <= ?"
                + " and m.sent_at >= coalesce((select mb.history_from from patient_engagement.cm_member mb where mb.tenant_id = m.tenant_id and mb.conversation_id = m.conversation_id"
                + " and mb.actor_id = ?), '-infinity'::timestamptz) on conflict do nothing", actor, ts(at), t, conversationId, ts(at), actor);
    }

    @Override
    public boolean acknowledge(String t, String messageId, String actor, String name, Instant at) {
        return jdbc.update("update patient_engagement.cm_receipt set ack_at = ?, ack_name = ? where tenant_id = ? and message_id = ? and actor_id = ? and ack_at is null",
                ts(at), name, t, messageId, actor) == 1;
    }

    @Override
    public void hide(String t, String messageId, String actor, Instant at) {
        jdbc.update("insert into patient_engagement.cm_hidden (tenant_id, message_id, actor_id, hidden_at) values (?,?,?,?) on conflict do nothing", t, messageId, actor, ts(at));
    }

    @Override
    public boolean markCharted(String t, String messageId, String noteId, String by, Instant at) {
        return jdbc.update("update patient_engagement.cm_message set charted_note_id = ?, charted_by = ?, charted_at = ? where tenant_id = ? and id = ? and charted_note_id is null",
                noteId, by, ts(at), t, messageId) == 1;
    }

    @Override
    public void clearEscalation(String t, String messageId) {
        jdbc.update("update patient_engagement.cm_message set escalate_at = null where tenant_id = ? and id = ? and escalated_at is null", t, messageId);
    }

    @Override
    public List<Message> dueForEscalation(String t, Instant now, int limit) {
        return withRefs(t, jdbc.query("select " + MSG + " from patient_engagement.cm_message m where tenant_id = ? and escalate_at is not null and escalated_at is null and escalate_at <= ?"
                + " and not exists (select 1 from patient_engagement.cm_receipt r where r.tenant_id = m.tenant_id and r.message_id = m.id and r.ack_at is not null)"
                + " order by escalate_at limit ? for update of m skip locked", (rs, i) -> msg(rs), t, ts(now), limit));
    }

    @Override
    public void markEscalated(String t, String messageId, String escalationId, Instant at) {
        jdbc.update("update patient_engagement.cm_message set escalated_at = ?, escalation_id = ? where tenant_id = ? and id = ? and escalated_at is null", ts(at), escalationId, t, messageId);
    }

    @Override
    public Optional<Settings> settings(String t) {
        return jdbc.query("select urgent_escalate_minutes, stat_escalate_minutes, updated_by, updated_at, version, chat_ack_counts_as_result_ack from patient_engagement.cm_settings where tenant_id = ?",
                (rs, i) -> new Settings((Integer) rs.getObject("urgent_escalate_minutes"), (Integer) rs.getObject("stat_escalate_minutes"), rs.getString("updated_by"),
                        ts(rs.getTimestamp("updated_at")), rs.getInt("version"), rs.getBoolean("chat_ack_counts_as_result_ack")), t).stream().findFirst();
    }

    @Override
    public void upsertSettings(String t, Settings s) {
        jdbc.update("insert into patient_engagement.cm_settings (tenant_id, urgent_escalate_minutes, stat_escalate_minutes, updated_by, updated_at, version, chat_ack_counts_as_result_ack) values (?,?,?,?,?,?,?)"
                + " on conflict (tenant_id) do update set urgent_escalate_minutes = excluded.urgent_escalate_minutes, stat_escalate_minutes = excluded.stat_escalate_minutes,"
                + " updated_by = excluded.updated_by, updated_at = excluded.updated_at, version = excluded.version, chat_ack_counts_as_result_ack = excluded.chat_ack_counts_as_result_ack",
                t, s.urgentEscalateMinutes(), s.statEscalateMinutes(), s.updatedBy(), ts(s.updatedAt()), s.version(), s.chatAckCountsAsResultAck());
    }
}
